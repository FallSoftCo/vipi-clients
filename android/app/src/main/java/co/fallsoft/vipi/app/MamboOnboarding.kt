package co.fallsoft.vipi.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.GuestAwaitingInviterCard
import co.fallsoft.vipi.immersion.BundledImmersionExample
import co.fallsoft.vipi.immersion.DownloadFailure
import co.fallsoft.vipi.immersion.DownloadPair
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageChoiceMenu
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.VipiLanguage
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.rememberPracticeOptions
import co.fallsoft.vipi.immersion.translationLanguages
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.PredictiveBackHost
import co.fallsoft.vipi.ui.PrimaryButton
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMark
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.rememberWaterClock
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiPressScale
import co.fallsoft.vipi.ui.vipiStepTransition
import kotlinx.coroutines.launch

internal const val VIPI_HOME_URL = "https://mambovipi.app"

/**
 * Platform-neutral invite copy: the homepage resolves the user's store on the receiving device, so
 * an Android share never assumes an iPhone or vice versa.
 */
internal fun mamboShareMessage(context: android.content.Context): String =
    context.getString(R.string.mambo_share_text, VIPI_HOME_URL)

private enum class OnboardingPage {
    NAME,
    LANGUAGES,
    PREVIEW,
    NOTIFICATIONS,
}

@Composable
internal fun MamboOnboarding(model: VipiModel) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    var previewMode by rememberSaveable { mutableStateOf(ImmersionMode.FULL_MESSAGES) }
    val pages = OnboardingPage.entries
    val current = pages[page.coerceIn(pages.indices)]
    val waterClock = rememberWaterClock()
    val motionEnabled = rememberVipiMotionEnabled()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val sceneMode =
        if (current == OnboardingPage.PREVIEW && previewMode == ImmersionMode.FULL_MESSAGES)
            ImmersionMode.FULL_MESSAGES
        else ImmersionMode.NEW_WORD
    val canStepBack = (page > 0 || model.replayingGuide) && !accountSheet
    val stepBack: () -> Unit = { if (page > 0) page-- else model.closeGuide() }
    Box(Modifier.fillMaxSize().testTag("mambo-background")) {
        ConversationWaterScene(
            deep = sceneMode == ImmersionMode.FULL_MESSAGES,
            model.animateConversationBackground,
            Modifier.matchParentSize(),
            waterClock,
            plainBackground = prefersIncreasedContrast(),
            calmWatermark = true,
        )
        PredictiveBackHost(
            enabled = canStepBack,
            onBack = stepBack,
            motionEnabled = motionEnabled,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Column(Modifier.safeDrawingPadding().imePadding().widthIn(max = 680.dp).fillMaxSize()) {
                OnboardingHeader(
                    page,
                    pages.size,
                    showBack = page > 0 || model.replayingGuide,
                    onBack = stepBack,
                )
                AnimatedContent(
                    targetState = current,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        vipiStepTransition(
                            fromStep = initialState.ordinal,
                            toStep = targetState.ordinal,
                            rtl = rtl,
                            motionEnabled = motionEnabled,
                            gentle = true,
                        )
                    },
                    label = "mambo-onboarding-page",
                ) { activePage ->
                    when (activePage) {
                        OnboardingPage.NAME ->
                            MamboNamePage(
                                model = model,
                                motionEnabled = motionEnabled,
                                onContinue = { page++ },
                                onSignIn =
                                    if (model.authentication.userID == null)
                                        ({ accountSheet = true })
                                    else null,
                            )
                        OnboardingPage.LANGUAGES ->
                            MamboLanguagesPage(model) {
                                model.confirmTourLanguages()
                                page++
                            }
                        OnboardingPage.PREVIEW ->
                            MamboPreviewPage(
                                model = model,
                                mode = previewMode,
                                onModeChange = { previewMode = it },
                                onContinue = { page++ },
                            )
                        OnboardingPage.NOTIFICATIONS ->
                            MamboNotificationsPage(
                                model = model,
                                accountSheetOpen = accountSheet,
                                onRequestSignIn = { accountSheet = true },
                                onFinish = {
                                    if (model.authentication.userID != null || model.replayingGuide)
                                        model.finishGuide()
                                    else accountSheet = true
                                },
                            )
                    }
                }
            }
        }
        if (accountSheet)
            MamboAccountSheet(
                model,
                signIn = current == OnboardingPage.NAME,
                onDismiss = {
                    accountSheet = false
                    if (model.authentication.userID == null) model.pendingDeveloperChat = false
                },
                onContinueWithoutAccount = {
                    accountSheet = false
                    model.pendingDeveloperChat = false
                    if (current != OnboardingPage.NAME) model.continueWithoutAccount()
                },
            )
    }
}

@Composable
private fun OnboardingHeader(page: Int, pageCount: Int, showBack: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_back))
            }
        } else {
            VipiMark(34)
            Spacer(Modifier.width(10.dp))
        }
        Text(
            stringResource(R.string.mambo_wordmark),
            fontSize = 25.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-.7).sp,
        )
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(R.string.mambo_step, page + 1, pageCount),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("mambo-step"),
        )
    }
}

@Composable
internal fun OnboardingCopy(
    title: String,
    detail: String,
    titleSize: TextUnit = 36.sp,
    titleTag: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            title,
            fontSize = titleSize,
            lineHeight = titleSize,
            fontWeight = FontWeight.Bold,
            modifier =
                Modifier.semantics { heading() }
                    .then(titleTag?.let { Modifier.testTag(it) } ?: Modifier),
        )
        Text(
            detail,
            fontSize = 19.sp,
            lineHeight = 28.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MamboNamePage(
    model: VipiModel,
    motionEnabled: Boolean,
    onContinue: () -> Unit,
    onSignIn: (() -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    val invitedUsername = model.invitationUsername
    val resolvedInviterName =
        (model.pendingInvitation?.inviterName
                ?: model.pendingInvitation?.inviter?.displayName
                ?: invitedUsername)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    val isGroupInvite = model.pendingInvitation?.isGroup == true
    val hasInvitation = invitedUsername != null || model.pendingInvitation != null
    val compactLandscape = LocalConfiguration.current.screenHeightDp < 500
    var lastInvited by remember { mutableStateOf(invitedUsername) }
    if (invitedUsername != null) lastInvited = invitedUsername
    val primaryGuestStart: () -> Unit = {
        scope.launch { startGuestSessionFlow(model, forceOrganic = !hasInvitation) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (compactLandscape) 20.dp else 24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement =
                Arrangement.spacedBy(
                    if (compactLandscape) 8.dp else 14.dp,
                    if (compactLandscape) Alignment.Top else Alignment.CenterVertically,
                ),
        ) {
            if (!compactLandscape) {
                Text(
                    text = stringResource(R.string.mambo_heading),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("mambo-eyebrow"),
                )
            }
            OnboardingCopy(
                stringResource(R.string.mambo_hero_headline),
                stringResource(R.string.mambo_hero_subtitle),
                titleSize = if (compactLandscape) 24.sp else 32.sp,
                titleTag = "mambo-name-title",
            )
            OnboardingHeroChatCard(compact = compactLandscape)
            if (!compactLandscape) {
                Text(
                    text = stringResource(R.string.mambo_meaning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (model.guestAwaitingInviter) {
                GuestAwaitingInviterCard(
                    busy = model.guestStarting,
                    onRetry = { scope.launch { startGuestSessionFlow(model) } },
                    onSignIn = { onSignIn?.invoke() },
                )
            }
            model.guestNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("mambo-guest-notice"),
                )
            }
            AnimatedVisibility(
                visible = hasInvitation && !model.guestAwaitingInviter,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().testTag("mambo-invitation-banner"),
                ) {
                    Column(
                        Modifier.padding(if (compactLandscape) 12.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val activeInvited = invitedUsername ?: lastInvited
                        Text(
                            when {
                                isGroupInvite ->
                                    stringResource(R.string.guest_group_invite_sign_in_notice)
                                activeInvited != null ->
                                    stringResource(R.string.mambo_invite_ready_user, activeInvited)
                                else -> stringResource(R.string.mambo_invite_ready)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        TextButton(
                            onClick = {
                                model.clearInvitationUsername()
                                model.dismissInvitationError(discard = true)
                            },
                            modifier = Modifier.testTag("mambo-dismiss-invitation"),
                        ) {
                            Text(stringResource(R.string.mambo_dismiss_invitation))
                        }
                    }
                }
            }
            if (compactLandscape) {
                Spacer(Modifier.height(4.dp))
                MamboNameActions(
                    model = model,
                    hasInvitation = hasInvitation,
                    isGroupInvite = isGroupInvite,
                    inviterName = resolvedInviterName,
                    compact = true,
                    motionEnabled = motionEnabled,
                    onContinue = onContinue,
                    onSignIn = onSignIn,
                    onStartGuest = primaryGuestStart,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
        if (!compactLandscape) {
            Spacer(Modifier.height(10.dp))
            MamboNameActions(
                model = model,
                hasInvitation = hasInvitation,
                isGroupInvite = isGroupInvite,
                inviterName = resolvedInviterName,
                compact = false,
                motionEnabled = motionEnabled,
                onContinue = onContinue,
                onSignIn = onSignIn,
                onStartGuest = primaryGuestStart,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MamboNameActions(
    model: VipiModel,
    hasInvitation: Boolean,
    isGroupInvite: Boolean,
    inviterName: String?,
    compact: Boolean,
    motionEnabled: Boolean,
    onContinue: () -> Unit,
    onSignIn: (() -> Unit)?,
    onStartGuest: () -> Unit,
) {
    if (isGroupInvite && onSignIn != null) {
        val signInInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = onSignIn,
            interactionSource = signInInteraction,
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = if (compact) 48.dp else 56.dp)
                    .vipiPressScale(signInInteraction, motionEnabled = motionEnabled)
                    .testTag("mambo-invitation-sign-in"),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(
                stringResource(R.string.inbox_sign_in),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        TextButton(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("mambo-continue"),
        ) {
            Text(stringResource(R.string.mambo_see_how_it_works))
        }
    } else if (model.authentication.userID == null) {
        Box(
            Modifier.fillMaxWidth()
                .testTag(if (hasInvitation) "mambo-start-invite-guest" else "mambo-try-now")
        ) {
            PrimaryButton(
                title =
                    when {
                        hasInvitation && !inviterName.isNullOrBlank() ->
                            stringResource(R.string.guest_join_to_chat_with_friend, inviterName)
                        hasInvitation -> stringResource(R.string.guest_join_to_chat)
                        else -> stringResource(R.string.guest_try_it_now)
                    },
                busy = model.guestStarting,
                onClick = onStartGuest,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(
                onClick = onContinue,
                modifier = Modifier.heightIn(min = 44.dp).testTag("mambo-continue"),
            ) {
                Text(stringResource(R.string.mambo_see_how_it_works))
            }
            if (onSignIn != null) {
                TextButton(
                    onClick = onSignIn,
                    modifier = Modifier.heightIn(min = 44.dp).testTag("mambo-sign-in"),
                ) {
                    Text(stringResource(R.string.inbox_sign_in))
                }
            }
        }
    } else {
        PrimaryButton(stringResource(R.string.continue_action), onClick = onContinue)
    }
}

@Composable
private fun OnboardingHeroChatCard(compact: Boolean = false) {
    val palette = vipiPalette()
    val mayaText = stringResource(R.string.mambo_hero_maya_message)
    val mayaWord = stringResource(R.string.mambo_hero_maya_word)
    val styledMaya =
        remember(mayaText, mayaWord, palette.practiceInk, palette.practiceFill) {
            buildAnnotatedString {
                val index = mayaText.indexOf(mayaWord, ignoreCase = false)
                if (mayaWord.isNotEmpty() && index >= 0) {
                    append(mayaText.substring(0, index))
                    withStyle(
                        SpanStyle(
                            color = palette.practiceInk,
                            background = palette.practiceFill,
                            fontWeight = FontWeight.SemiBold,
                        )
                    ) {
                        append(mayaText.substring(index, index + mayaWord.length))
                    }
                    append(mayaText.substring(index + mayaWord.length))
                } else {
                    append(mayaText)
                }
            }
        }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, palette.outline.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth().testTag("mambo-hero-chat"),
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(0.88f).align(Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_sample_sender),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Box(
                    Modifier.background(
                            palette.incoming,
                            RoundedCornerShape(16.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = styledMaya,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.ink,
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth(0.88f)
                    .align(Alignment.End)
                    .wrapContentWidth(Alignment.End)
                    .background(palette.outgoing, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.mambo_hero_you_reply),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.outgoingInk,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.mambo_hero_encryption_caption),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                )
            }
        }
    }
}

@Composable
private fun MamboLanguagesPage(model: VipiModel, onContinue: () -> Unit) {
    val practice = rememberPracticeOptions()
    val context = LocalContext.current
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
            NeuralVoiceStore.autoDownloadIfNeeded(
                context,
                model.targetLanguage,
                allowCellular = model.tourDownloads.cellular,
            )
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            OnboardingCopy(
                stringResource(R.string.mambo_languages_heading),
                stringResource(R.string.mambo_languages_detail),
                titleTag = "mambo-languages-title",
            )
            Text(stringResource(R.string.mambo_download_selection))
            TourDownloadNetwork(model)
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                LanguageField(
                    stringResource(R.string.mambo_i_speak),
                    model.knownLanguage,
                    translationLanguages,
                    "mambo-known-language",
                ) {
                    model.selectKnown(it)
                    if (model.tourDownloads.selected != null) model.confirmTourLanguages()
                }
                LanguageField(
                    stringResource(R.string.mambo_im_learning),
                    model.targetLanguage,
                    practice.targets(model.knownLanguage, model.targetLanguage),
                    "mambo-target-language",
                ) {
                    model.selectTarget(it)
                    model.confirmTourLanguages()
                }
                if (practice.missingVoice(model.targetLanguage))
                    Text(
                        stringResource(
                            R.string.voice_download_needed,
                            languageName(model.targetLanguage),
                        )
                    )
            }
            TourDownloadStatus(model)
            Spacer(Modifier.height(12.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Spacer(Modifier.height(12.dp))
        PrimaryButton(stringResource(R.string.continue_action), onClick = onContinue)
        Spacer(Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MamboPreviewPage(
    model: VipiModel,
    mode: ImmersionMode,
    onModeChange: (ImmersionMode) -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(
        model,
        model.screen,
        model.knownLanguage,
        model.targetLanguage,
        model.replayingGuide,
    ) {
        if (model.screen == Screen.WELCOME && !model.replayingGuide) {
            model.confirmTourLanguages()
            if (model.translationFactory == null) {
                NativePronunciationStore.autoDownloadIfNeeded(
                    context,
                    model.targetLanguage,
                    allowCellular = model.tourDownloads.cellular,
                )
                NeuralVoiceStore.autoDownloadIfNeeded(
                    context,
                    model.targetLanguage,
                    allowCellular = model.tourDownloads.cellular,
                )
            }
        }
    }
    val target = languageName(model.targetLanguage)
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            OnboardingCopy(
                stringResource(R.string.mambo_preview_heading),
                stringResource(R.string.mambo_preview_detail, target),
                titleTag = "mambo-preview-title",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val view = LocalView.current
                val previewMotionEnabled = rememberVipiMotionEnabled()
                ImmersionMode.entries.forEach { choice ->
                    val active = choice == mode
                    val chipPulse = remember { Animatable(1f) }
                    var wasActive by remember { mutableStateOf(active) }
                    LaunchedEffect(active, previewMotionEnabled) {
                        if (active != wasActive) {
                            wasActive = active
                            if (active && previewMotionEnabled) {
                                chipPulse.snapTo(0.84f)
                                chipPulse.animateTo(1f, VipiMotion.bouncyMicroSpec(true))
                            } else {
                                chipPulse.snapTo(1f)
                            }
                        }
                    }
                    val label =
                        stringResource(
                            if (choice == ImmersionMode.FULL_MESSAGES) R.string.immersion_mode_full
                            else R.string.immersion_mode_words_short
                        )
                    val icon =
                        if (choice == ImmersionMode.FULL_MESSAGES) Icons.Outlined.Anchor
                        else Icons.Outlined.Waves
                    val modifier =
                        Modifier.testTag("tutorial-mode-${choice.name}").semantics {
                            selected = active
                        }
                    val iconModifier =
                        Modifier.size(18.dp).graphicsLayer {
                            scaleX = chipPulse.value
                            scaleY = chipPulse.value
                        }
                    if (active) {
                        FilledTonalButton(onClick = {}, modifier = modifier) {
                            Icon(icon, null, iconModifier)
                            Spacer(Modifier.width(6.dp))
                            Text(label)
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                VipiHaptics.selectionTick(view)
                                onModeChange(choice)
                            },
                            modifier = modifier,
                        ) {
                            Icon(icon, null, iconModifier)
                            Spacer(Modifier.width(6.dp))
                            Text(label)
                        }
                    }
                }
            }
            Text(
                if (mode == ImmersionMode.NEW_WORD) stringResource(R.string.mambo_shallow_detail)
                else stringResource(R.string.mambo_deep_detail, target),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BundledImmersionExample(
                model.knownLanguage,
                model.targetLanguage,
                mode,
                downloadsEnabled = model.translationFactory == null,
            )
            TourDownloadStatus(model)
            Spacer(Modifier.height(12.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Spacer(Modifier.height(12.dp))
        PrimaryButton(stringResource(R.string.continue_action), onClick = onContinue)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun TourDownloadNetwork(model: VipiModel) {
    val setup = model.tourDownloads
    val view = LocalView.current
    Row(
        Modifier.fillMaxWidth()
            .toggleable(
                value = setup.cellular,
                role = Role.Switch,
                onValueChange = {
                    VipiHaptics.selectionTick(view)
                    setup.allowCellular(it)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Switch(checked = setup.cellular, onCheckedChange = null)
        Text(stringResource(R.string.languages_allow_mobile_data))
    }
}

@Composable
internal fun TourDownloadStatus(model: VipiModel) {
    val setup = model.tourDownloads
    val pair = setup.selected ?: return
    if (pair != DownloadPair(model.knownLanguage, model.targetLanguage)) return
    val state = setup.downloads
    Column(
        Modifier.fillMaxWidth().testTag("mambo-pack-status"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(
                R.string.mambo_pack_title,
                languageName(pair.source),
                languageName(pair.target),
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        if (state.checking || state.busy)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        val message =
            when {
                state.checking -> R.string.languages_checking
                setup.awaitingNetwork &&
                    (state.busy || state.message == DownloadFailure.DOWNLOAD) ->
                    if (setup.cellular) R.string.mambo_waiting_network
                    else R.string.mambo_downloading_wifi
                state.busy -> R.string.languages_downloading
                state.ready -> R.string.languages_ready
                else -> state.message?.label ?: R.string.languages_status_unavailable
            }
        Text(
            if (message == R.string.languages_ready)
                stringResource(message, languageName(pair.source), languageName(pair.target))
            else stringResource(message)
        )
        if (
            !state.ready &&
                !state.checking &&
                !state.busy &&
                !(setup.awaitingNetwork && state.message == DownloadFailure.DOWNLOAD)
        )
            TextButton(onClick = { model.confirmTourLanguages(retry = true) }) {
                Text(stringResource(R.string.try_again))
            }
    }
}

@Composable
private fun LanguageField(
    label: String,
    code: String,
    options: List<VipiLanguage>,
    tag: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth().testTag(tag),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
            ) {
                Text(
                    languageLabel(code),
                    Modifier.weight(1f),
                    fontSize = 17.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                )
                Icon(Icons.Outlined.ExpandMore, null)
            }
            LanguageChoiceMenu(
                expanded,
                code,
                options,
                { expanded = false },
                onSelect,
                confirmCurrent = true,
            ) {
                languageLabel(it.code)
            }
        }
    }
}

private fun languageLabel(code: String): String {
    val name = languageName(code)
    val localName = translationLanguages.firstOrNull { it.code == code }?.localName ?: code
    return if (name.equals(localName, ignoreCase = true)) name else "$name · $localName"
}
