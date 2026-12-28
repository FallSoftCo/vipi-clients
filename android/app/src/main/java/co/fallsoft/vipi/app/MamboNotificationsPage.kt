package co.fallsoft.vipi.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.DeveloperContactCard
import co.fallsoft.vipi.chat.DeveloperContactPolicy
import co.fallsoft.vipi.chat.rememberDeveloperContactLauncher
import co.fallsoft.vipi.notifications.NotificationPromptSurface
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.openAndroidNotificationSettings
import co.fallsoft.vipi.notifications.shouldOpenNotificationSettings
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMark
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiPressScale

@Composable
internal fun MamboNotificationsPage(
    model: VipiModel,
    accountSheetOpen: Boolean = false,
    onRequestSignIn: () -> Unit = {},
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context) { context.getSharedPreferences("preferences", 0) }
    val activeChat = model.chat?.takeIf { it.ready && it.userID == model.authentication.userID }
    val showPreviews =
        activeChat?.notificationPreviews ?: (model.pendingNotificationPreviews ?: true)
    var allowed by remember(context) { mutableStateOf(PushDelivery.allowed(context)) }
    var asked by remember(prefs) { mutableStateOf(prefs.getBoolean("notificationAsked", false)) }
    var permissionCheckRevision by remember { mutableStateOf(0) }
    var declined by remember { mutableStateOf(false) }
    var settingsUnavailable by remember { mutableStateOf(false) }

    fun finishWithPreference() {
        if (activeChat == null) {
            model.selectOnboardingNotificationPreviews(showPreviews)
        }
        onFinish()
    }

    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowAllowed = PushDelivery.allowed(context)
                if (!allowed && nowAllowed) {
                    PushDelivery.request(context, registration = true)
                }
                allowed = nowAllowed
                model.notificationPrompts.refreshAvailability()
                permissionCheckRevision++
                if (nowAllowed) declined = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            val granted = PushDelivery.allowed(context)
            allowed = granted
            model.notificationPrompts.onPermissionResult()
            permissionCheckRevision++
            if (granted) {
                declined = false
                PushDelivery.request(context, registration = true)
                finishWithPreference()
            } else {
                declined = true
            }
        }

    fun requestNotifications() {
        settingsUnavailable = false
        if (activeChat == null) {
            model.selectOnboardingNotificationPreviews(showPreviews)
        }
        if (!shouldOpenNotificationSettings(context, asked)) {
            prefs.edit { putBoolean("notificationAsked", true) }
            asked = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!openAndroidNotificationSettings(context)) {
            settingsUnavailable = true
        }
    }

    LaunchedEffect(settingsUnavailable) {
        if (settingsUnavailable) VipiHaptics.actionReject(view)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            NotificationStatusHeroCard(allowed = allowed)
            OnboardingCopy(
                stringResource(R.string.mambo_notifications_heading),
                stringResource(R.string.mambo_notifications_detail),
                titleTag = "mambo-notifications-title",
            )
            // Live tactile lockscreen notification preview card
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.settings_example),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.secondary,
                )
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = palette.surface,
                    shadowElevation = 2.dp,
                    border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.8f)),
                    modifier =
                        Modifier.fillMaxWidth().testTag("mambo-notification-preview").semantics(
                            mergeDescendants = true
                        ) {
                            liveRegion = LiveRegionMode.Polite
                        },
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VipiMark(42)
                        AnimatedContent(
                            targetState = showPreviews,
                            transitionSpec = {
                                fadeIn(VipiMotion.fadeSpec(motionEnabled)) togetherWith
                                    fadeOut(VipiMotion.fadeSpec(motionEnabled))
                            },
                            modifier = Modifier.weight(1f),
                            label = "notification-preview-content",
                        ) { previewsEnabled ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (previewsEnabled)
                                            stringResource(R.string.settings_sample_sender)
                                        else stringResource(R.string.app_brand_name),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.ink,
                                    )
                                    Text(
                                        stringResource(R.string.mambo_notifications_preview_now),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.secondary,
                                    )
                                }
                                Text(
                                    stringResource(
                                        if (previewsEnabled) R.string.settings_sample_message
                                        else R.string.notification_new_message_body
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.secondary,
                                )
                            }
                        }
                    }
                }
            }
            // Tactile Preview Toggle Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color =
                    if (showPreviews) palette.practiceFill.copy(alpha = 0.65f) else palette.surface,
                border = BorderStroke(1.dp, palette.separator),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .testTag("mambo-notification-previews")
                        .toggleable(
                            value = showPreviews,
                            role = Role.Switch,
                            onValueChange = { enabled ->
                                VipiHaptics.selectionTick(view)
                                model.selectOnboardingNotificationPreviews(enabled)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier =
                            Modifier.size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.action.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Visibility,
                            contentDescription = null,
                            tint = palette.action,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.settings_message_previews),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink,
                        )
                        Text(
                            stringResource(
                                if (showPreviews) R.string.mambo_notifications_previews_on_detail
                                else R.string.mambo_notifications_previews_off_detail
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondary,
                        )
                    }
                    Switch(checked = showPreviews, onCheckedChange = null)
                }
            }
            AnimatedVisibility(
                visible = allowed,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.action.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, palette.action.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth().testTag("mambo-notifications-enabled"),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            null,
                            tint = palette.action,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            stringResource(R.string.mambo_notifications_enabled),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = palette.action,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = !allowed && declined,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.subdued,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.mambo_notifications_denied),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondary,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            AnimatedVisibility(
                visible = settingsUnavailable,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                Text(
                    stringResource(R.string.notification_open_android_settings_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.failed,
                )
            }
            NotificationPrivacySealCard()
            OnboardingDeveloperContactSlot(
                model = model,
                activeChat = activeChat,
                showPreviews = showPreviews,
                accountSheetOpen = accountSheetOpen,
                onRequestSignIn = onRequestSignIn,
                onFinishWithPreference = ::finishWithPreference,
            )
            Spacer(Modifier.height(12.dp))
        }
        HorizontalDivider(color = palette.separator.copy(alpha = 0.6f))
        Spacer(Modifier.height(12.dp))
        MamboNotificationsFooter(
            model = model,
            allowed = allowed,
            asked = asked,
            permissionCheckRevision = permissionCheckRevision,
            motionEnabled = motionEnabled,
            onFinishWithPreference = ::finishWithPreference,
            onRequestNotifications = ::requestNotifications,
        )
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun NotificationPrivacySealCard() {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.subdued,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(18.dp).padding(top = 2.dp),
            )
            Text(
                "${stringResource(R.string.mambo_notifications_privacy_note)} ${stringResource(R.string.mambo_encryption)}",
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = palette.secondary,
            )
        }
    }
}

@Composable
private fun NotificationStatusHeroCard(allowed: Boolean) {
    val palette = vipiPalette()
    val warmStart = if (allowed) Color(0xFF4B8E78) else Color(0xFFE08C79)
    val warmEnd = if (allowed) Color(0xFF2E5C63) else Color(0xFF2E3559)
    Surface(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(warmStart, warmEnd)))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (allowed) Icons.Outlined.CheckCircle else Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (allowed) "Delivery Active" else "Delivery Paused",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                Text(
                    if (allowed) "Encrypted alerts arrive gently on time."
                    else "Turn on alerts so friends' notes reach you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.24f)) {
                Text(
                    if (allowed) "ON" else "OFF",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun MamboNotificationsFooter(
    model: VipiModel,
    allowed: Boolean,
    asked: Boolean,
    permissionCheckRevision: Int,
    motionEnabled: Boolean,
    onFinishWithPreference: () -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val context = LocalContext.current
    if (allowed) {
        val startInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = onFinishWithPreference,
            interactionSource = startInteraction,
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .vipiPressScale(startInteraction, motionEnabled = motionEnabled)
                    .testTag("mambo-start"),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 17.dp),
        ) {
            Text(
                stringResource(R.string.mambo_start),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
        }
    } else {
        val useSettings =
            remember(context, asked, permissionCheckRevision) {
                shouldOpenNotificationSettings(context, asked)
            }
        val enableInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = onRequestNotifications,
            interactionSource = enableInteraction,
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .vipiPressScale(enableInteraction, motionEnabled = motionEnabled)
                    .testTag(
                        if (useSettings) "mambo-notification-settings"
                        else "mambo-enable-notifications"
                    ),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 17.dp),
        ) {
            Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(
                    if (useSettings) R.string.notification_settings_button
                    else R.string.mambo_notifications_turn_on
                ),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        TextButton(
            onClick = {
                model.notificationPrompts.dismissInboxPrompt(NotificationPromptSurface.EMPTY_INBOX)
                onFinishWithPreference()
            },
            colors =
                ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("mambo-start"),
        ) {
            Text(
                stringResource(R.string.notification_reply_later),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun OnboardingDeveloperContactSlot(
    model: VipiModel,
    activeChat: co.fallsoft.vipi.chat.ChatSession?,
    showPreviews: Boolean,
    accountSheetOpen: Boolean,
    onRequestSignIn: () -> Unit,
    onFinishWithPreference: () -> Unit,
) {
    val hasPendingInvitation = model.invitationUsername != null || model.pendingInvitation != null
    if (
        !DeveloperContactPolicy.shouldShow(activeChat, hasPendingInvitation = hasPendingInvitation)
    ) {
        return
    }
    val devChat =
        rememberDeveloperContactLauncher(
            model = model,
            chat = activeChat,
            enabled = activeChat != null,
            isOriginActive = { !accountSheetOpen },
            onUnavailableSignedOut = {
                if (model.pendingNotificationPreviews == null) {
                    model.selectOnboardingNotificationPreviews(showPreviews)
                }
                onRequestSignIn()
            },
            onUnavailableSignedIn = onFinishWithPreference,
        )
    DeveloperContactCard(
        busy = devChat.busy,
        errorMessage = devChat.error,
        onStartChat = devChat.start,
    )
}
