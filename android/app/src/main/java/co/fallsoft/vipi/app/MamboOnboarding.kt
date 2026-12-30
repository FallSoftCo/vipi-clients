package co.fallsoft.vipi.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.GuestAwaitingInviterCard
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.PredictiveBackHost
import co.fallsoft.vipi.ui.PrimaryButton
import co.fallsoft.vipi.ui.VipiBrandText
import co.fallsoft.vipi.ui.VipiMark
import co.fallsoft.vipi.ui.VipiWordmarkFontFamily
import co.fallsoft.vipi.ui.VipiWordmarkGreeting
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.rememberWaterClock
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiPressScale
import co.fallsoft.vipi.ui.vipiStepTransition
import co.fallsoft.vipi.ui.vipiWordmarkInkColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val VIPI_HOME_URL = "https://mambovipi.app"

/**
 * Platform-neutral invite copy: the homepage resolves the user's store on the receiving device, so
 * an Android share never assumes an iPhone or vice versa.
 */
internal fun mamboShareMessage(context: android.content.Context): String =
    context.getString(R.string.mambo_share_text, VIPI_HOME_URL)

internal enum class OnboardingPage {
    WELCOME,
    DEMO,
    NOTIFICATIONS,
}

internal enum class WelcomePrimaryActionKind {
    CONTINUE_TO_DEMO,
    JOIN_INVITE_AS_GUEST,
    SIGN_IN_GROUP_INVITE,
}

internal data class OnboardingWelcomeSpec(
    val primaryActionKind: WelcomePrimaryActionKind,
    val showSecondarySignIn: Boolean,
    val inviterDisplayName: String?,
    val isGroupInvite: Boolean,
    val hasInvitation: Boolean,
)

internal fun resolveOnboardingWelcomeSpec(
    hasUserId: Boolean,
    invitationUsername: String?,
    inviterName: String?,
    inviterDisplayName: String?,
    isGroupInvite: Boolean,
    hasPendingInvitation: Boolean,
): OnboardingWelcomeSpec {
    val hasInvitation = invitationUsername != null || hasPendingInvitation
    val resolvedName =
        listOf(inviterName, inviterDisplayName, invitationUsername).firstNotNullOfOrNull { candidate
            ->
            candidate?.trim()?.takeIf { it.isNotEmpty() }
        }
    val primaryKind =
        when {
            !hasUserId && hasInvitation && isGroupInvite ->
                WelcomePrimaryActionKind.SIGN_IN_GROUP_INVITE
            !hasUserId && hasInvitation -> WelcomePrimaryActionKind.JOIN_INVITE_AS_GUEST
            else -> WelcomePrimaryActionKind.CONTINUE_TO_DEMO
        }
    return OnboardingWelcomeSpec(
        primaryActionKind = primaryKind,
        showSecondarySignIn =
            !hasUserId && primaryKind != WelcomePrimaryActionKind.SIGN_IN_GROUP_INVITE,
        inviterDisplayName = resolvedName,
        isGroupInvite = isGroupInvite,
        hasInvitation = hasInvitation,
    )
}

internal fun shouldSuppressOnboardingFishCanvas(
    replayingGuide: Boolean,
    page: OnboardingPage,
): Boolean = !replayingGuide || page == OnboardingPage.WELCOME || page == OnboardingPage.DEMO

@Composable
internal fun MamboOnboarding(model: VipiModel) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    val pages = OnboardingPage.entries
    val current = pages[page.coerceIn(pages.indices)]
    val waterClock = rememberWaterClock()
    val motionEnabled = rememberVipiMotionEnabled()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val sceneMode =
        if (current == OnboardingPage.DEMO) ImmersionMode.FULL_MESSAGES else ImmersionMode.NEW_WORD
    val canStepBack = (page > 0 || model.replayingGuide) && !accountSheet
    val stepBack: () -> Unit = { if (page > 0) page-- else model.closeGuide() }

    LaunchedEffect(model.replayingGuide, model.authentication.userID) {
        if (!model.replayingGuide && model.authentication.userID == null) {
            model.markFreshV113OnboardingSeen()
        }
    }

    val suppressFishCanvas = shouldSuppressOnboardingFishCanvas(model.replayingGuide, current)
    Box(Modifier.fillMaxSize().testTag("mambo-background")) {
        ConversationWaterScene(
            deep = sceneMode == ImmersionMode.FULL_MESSAGES,
            model.animateConversationBackground,
            Modifier.matchParentSize(),
            waterClock,
            plainBackground = prefersIncreasedContrast() || suppressFishCanvas,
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
                        OnboardingPage.WELCOME ->
                            MamboWelcomePage(
                                model = model,
                                motionEnabled = motionEnabled,
                                onContinue = { page++ },
                                onSignIn =
                                    if (model.authentication.userID == null)
                                        ({ accountSheet = true })
                                    else null,
                            )
                        OnboardingPage.DEMO -> MamboDemoPage(model = model, onContinue = { page++ })
                        OnboardingPage.NOTIFICATIONS ->
                            MamboNotificationsPage(
                                model = model,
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
                signIn = current == OnboardingPage.WELCOME,
                onDismiss = {
                    accountSheet = false
                    if (model.authentication.userID == null) model.pendingDeveloperChat = false
                },
                onContinueWithoutAccount = {
                    accountSheet = false
                    model.pendingDeveloperChat = false
                    if (current != OnboardingPage.WELCOME) model.continueWithoutAccount()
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
            fontFamily = VipiWordmarkFontFamily,
            fontSize = 27.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = vipiWordmarkInkColor(),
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
    detailSize: TextUnit = 19.sp,
    titleTag: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(if (detailSize < 17.sp) 6.dp else 14.dp)) {
        VipiBrandText(
            title,
            fontSize = titleSize,
            lineHeight = titleSize * 1.1f,
            fontWeight = FontWeight.Bold,
            modifier =
                Modifier.semantics { heading() }
                    .then(titleTag?.let { Modifier.testTag(it) } ?: Modifier),
        )
        VipiBrandText(
            detail,
            fontSize = detailSize,
            lineHeight = if (detailSize < 17.sp) 21.sp else 27.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MamboWelcomePage(
    model: VipiModel,
    motionEnabled: Boolean,
    onContinue: () -> Unit,
    onSignIn: (() -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = vipiPalette()
    val compactLandscape = LocalConfiguration.current.screenHeightDp < 500
    val mirrorVault = remember(context) { MirrorLocalVault.instance(context) }
    val vaultState by mirrorVault.stateFlow.collectAsState()
    val catalog = remember(vaultState.installedPackIds) { mirrorVault.currentCatalog() }
    LaunchedEffect(mirrorVault) {
        if (vaultState.activeIdentity == null) {
            withContext(Dispatchers.IO) { mirrorVault.loadOrDefaultIdentity() }
        }
    }
    val starterIdentity =
        remember(vaultState.activeIdentity) {
            vaultState.activeIdentity?.copy(mode = MirrorIdentityMode.AVATAR)
        }
    val waveClips = remember { listOf(MirrorActiveClipInstance(clipId = "wave_hi")) }
    val spec =
        resolveOnboardingWelcomeSpec(
            hasUserId = model.authentication.userID != null,
            invitationUsername = model.invitationUsername,
            inviterName = model.pendingInvitation?.inviterName,
            inviterDisplayName = model.pendingInvitation?.inviter?.displayName,
            isGroupInvite = model.pendingInvitation?.isGroup == true,
            hasPendingInvitation = model.pendingInvitation != null,
        )
    val startInviteGuest: () -> Unit = {
        scope.launch { startGuestSessionFlow(model, forceOrganic = false) }
    }
    val subtitleText =
        when {
            spec.hasInvitation && spec.isGroupInvite ->
                stringResource(R.string.guest_group_invite_sign_in_notice)
            spec.hasInvitation && !spec.inviterDisplayName.isNullOrBlank() ->
                stringResource(R.string.mambo_welcome_invite_friend, spec.inviterDisplayName)
            spec.hasInvitation -> stringResource(R.string.mambo_welcome_invite_generic)
            else -> stringResource(R.string.mambo_welcome_subtitle)
        }

    Column(Modifier.fillMaxSize().padding(horizontal = if (compactLandscape) 20.dp else 28.dp)) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement =
                Arrangement.spacedBy(
                    if (compactLandscape) 10.dp else 18.dp,
                    if (compactLandscape) Alignment.Top else Alignment.CenterVertically,
                ),
        ) {
            val stageSize = if (compactLandscape) 128.dp else 212.dp
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(stageSize)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    palette.practiceFill.copy(alpha = 0.85f),
                                    palette.surface.copy(alpha = 0.45f),
                                )
                            )
                        )
                        .testTag("mambo-welcome-illustration"),
            ) {
                if (starterIdentity != null) {
                    MirrorAvatarCanvas(
                        identity = starterIdentity,
                        catalog = catalog,
                        surface = MirrorRenderSurface.MIRROR_STUDIO,
                        activeClips = waveClips,
                        stageOptions =
                            MirrorAvatarStageOptions(
                                borderless = true,
                                framing = MirrorFraming.FULL_BODY,
                            ),
                        modifier = Modifier.size(stageSize * 0.86f),
                    )
                } else {
                    VipiMark(if (compactLandscape) 64 else 88)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 4.dp else 8.dp),
            ) {
                VipiWordmarkGreeting(
                    text = stringResource(R.string.mambo_heading),
                    fontSize = if (compactLandscape) 32.sp else 42.sp,
                    showFlourish = !compactLandscape,
                    modifier = Modifier.semantics { heading() }.testTag("mambo-name-title"),
                )
                Text(
                    text = stringResource(R.string.mambo_meaning),
                    fontSize = if (compactLandscape) 13.5.sp else 15.sp,
                    lineHeight = if (compactLandscape) 18.sp else 21.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    color = palette.secondary,
                    modifier = Modifier.widthIn(max = 360.dp).testTag("mambo-meaning"),
                )
                VipiBrandText(
                    text = subtitleText,
                    fontSize = if (compactLandscape) 17.sp else 21.sp,
                    lineHeight = if (compactLandscape) 22.sp else 27.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier.padding(top = if (compactLandscape) 2.dp else 6.dp)
                            .widthIn(max = 360.dp)
                            .testTag("mambo-welcome-subtitle"),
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
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("mambo-guest-notice"),
                )
            }
            if (compactLandscape) {
                Spacer(Modifier.height(4.dp))
                MamboWelcomeActions(
                    model = model,
                    spec = spec,
                    compact = true,
                    motionEnabled = motionEnabled,
                    onContinue = onContinue,
                    onSignIn = onSignIn,
                    onJoinInvite = startInviteGuest,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        if (!compactLandscape) {
            Spacer(Modifier.height(12.dp))
            MamboWelcomeActions(
                model = model,
                spec = spec,
                compact = false,
                motionEnabled = motionEnabled,
                onContinue = onContinue,
                onSignIn = onSignIn,
                onJoinInvite = startInviteGuest,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MamboWelcomeActions(
    model: VipiModel,
    spec: OnboardingWelcomeSpec,
    compact: Boolean,
    motionEnabled: Boolean,
    onContinue: () -> Unit,
    onSignIn: (() -> Unit)?,
    onJoinInvite: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp),
    ) {
        when (spec.primaryActionKind) {
            WelcomePrimaryActionKind.SIGN_IN_GROUP_INVITE -> {
                val interaction = remember { MutableInteractionSource() }
                Button(
                    onClick = { onSignIn?.invoke() },
                    interactionSource = interaction,
                    shape = RoundedCornerShape(18.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = if (compact) 48.dp else 56.dp)
                            .vipiPressScale(interaction, motionEnabled = motionEnabled)
                            .testTag("mambo-invitation-sign-in"),
                ) {
                    Text(
                        stringResource(R.string.inbox_sign_in),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            WelcomePrimaryActionKind.JOIN_INVITE_AS_GUEST -> {
                Box(Modifier.fillMaxWidth().testTag("mambo-start-invite-guest")) {
                    PrimaryButton(
                        title =
                            if (!spec.inviterDisplayName.isNullOrBlank()) {
                                stringResource(
                                    R.string.guest_join_to_chat_with_friend,
                                    spec.inviterDisplayName,
                                )
                            } else {
                                stringResource(R.string.guest_join_to_chat)
                            },
                        busy = model.guestStarting,
                        onClick = onJoinInvite,
                    )
                }
            }
            WelcomePrimaryActionKind.CONTINUE_TO_DEMO -> {
                Box(Modifier.fillMaxWidth().testTag("mambo-continue")) {
                    PrimaryButton(
                        title = stringResource(R.string.continue_action),
                        onClick = onContinue,
                    )
                }
            }
        }
        if (spec.showSecondarySignIn && onSignIn != null) {
            TextButton(
                onClick = onSignIn,
                modifier = Modifier.heightIn(min = 44.dp).testTag("mambo-sign-in"),
            ) {
                Text(
                    stringResource(R.string.inbox_sign_in),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
