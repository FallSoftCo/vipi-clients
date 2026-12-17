package co.fallsoft.vipi.notifications

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlinx.coroutines.delay

internal tailrec fun <A> unwrapNotificationActivity(
    current: Any?,
    isActivity: (Any) -> A?,
    baseContextOf: (Any) -> Any?,
): A? {
    if (current == null) return null
    isActivity(current)?.let {
        return it
    }
    val next = baseContextOf(current)
    if (next == null || next === current) return null
    return unwrapNotificationActivity(next, isActivity, baseContextOf)
}

internal fun Context.findNotificationActivity(): Activity? =
    unwrapNotificationActivity(
        current = this,
        isActivity = { it as? Activity },
        baseContextOf = { (it as? ContextWrapper)?.baseContext },
    )

internal fun shouldOpenNotificationSettings(context: Context, askedBefore: Boolean): Boolean {
    val activity = context.findNotificationActivity()
    val showRationale =
        Build.VERSION.SDK_INT >= 33 &&
            activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS,
            )
    return resolveAndroidEnableAction(
        sdkInt = Build.VERSION.SDK_INT,
        permissionGranted = PushDelivery.permissionGranted(context),
        askedBefore = askedBefore,
        shouldShowRationale = showRationale,
    ) == NotificationEnableAction.OPEN_SETTINGS
}

internal fun openAndroidNotificationSettings(context: Context): Boolean = runCatching {
    val intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
    .isSuccess

@Composable
internal fun ObserveNotificationAvailability(
    coordinator: NotificationPromptCoordinator,
    onEnabled: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnEnabled by rememberUpdatedState(onEnabled)
    DisposableEffect(lifecycle, coordinator) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val wasAllowed = coordinator.notificationsAllowed
                val nowAllowed = coordinator.refreshAvailability()
                if (!wasAllowed && nowAllowed) currentOnEnabled()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@Composable
internal fun ReceivedMessageNotificationEffect(
    key: Any,
    eligible: Boolean,
    hasReceivedMessages: Boolean,
    isScrolling: () -> Boolean,
    foreground: () -> Boolean,
    onClear: () -> Unit,
    onOffer: () -> Unit,
    canOffer: () -> Boolean = { true },
) {
    val currentClear by rememberUpdatedState(onClear)
    val currentOffer by rememberUpdatedState(onOffer)
    val currentCanOffer by rememberUpdatedState(canOffer)
    LaunchedEffect(key, eligible, hasReceivedMessages) {
        if (!eligible) {
            currentClear()
            return@LaunchedEffect
        }
        if (!hasReceivedMessages) return@LaunchedEffect
        delay(550)
        if (!isScrolling() && foreground() && eligible && currentCanOffer()) currentOffer()
    }
}

@Composable
internal fun rememberNotificationEnableAction(
    coordinator: NotificationPromptCoordinator,
    onPermissionChanged: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            val nowAllowed = coordinator.onPermissionResult()
            if (nowAllowed) onPermissionChanged()
        }
    return {
        coordinator.clearSettingsUnavailable()
        if (coordinator.refreshAvailability()) {
            onPermissionChanged()
        } else if (!shouldOpenNotificationSettings(context, coordinator.permissionAsked)) {
            coordinator.markPermissionAsked()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!openAndroidNotificationSettings(context)) {
            coordinator.markSettingsUnavailable()
        }
    }
}

@Composable
private fun notificationPromptBorder(): BorderStroke =
    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

@Composable
private fun notificationPromptPillColors() =
    ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

@Composable
internal fun EmptyInboxNotificationCard(
    coordinator: NotificationPromptCoordinator,
    onPermissionChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    coordinator.stateRevision
    ObserveNotificationAvailability(coordinator, onPermissionChanged)
    val useSettings = shouldOpenNotificationSettings(context, coordinator.permissionAsked)
    val enableNotifications = rememberNotificationEnableAction(coordinator, onPermissionChanged)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        border = notificationPromptBorder(),
        modifier = modifier.fillMaxWidth().testTag("empty-inbox-notification-card"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 6.dp, bottom = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!largeText) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(top = 2.dp).size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Column(
                    Modifier.weight(1f).padding(top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.notification_prompt_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.notification_prompt_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        coordinator.dismissInboxPrompt(NotificationPromptSurface.EMPTY_INBOX)
                    },
                    modifier = Modifier.size(48.dp).testTag("empty-inbox-notification-dismiss"),
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.notification_reply_later),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            FilledTonalButton(
                onClick = enableNotifications,
                shape = CircleShape,
                colors = notificationPromptPillColors(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(end = 10.dp)
                        .heightIn(min = 48.dp)
                        .testTag("empty-inbox-notification-enable"),
            ) {
                Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (useSettings) R.string.notification_open_settings_button
                        else R.string.mambo_notifications_turn_on
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (coordinator.settingsUnavailable) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.notification_open_android_settings_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }
        }
    }
}

@Composable
internal fun PopulatedInboxNotificationBanner(
    coordinator: NotificationPromptCoordinator,
    onPermissionChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    coordinator.stateRevision
    ObserveNotificationAvailability(coordinator, onPermissionChanged)
    val useSettings = shouldOpenNotificationSettings(context, coordinator.permissionAsked)
    val enableNotifications = rememberNotificationEnableAction(coordinator, onPermissionChanged)
    val dismiss = { coordinator.dismissInboxPrompt(NotificationPromptSurface.POPULATED_INBOX) }
    val ctaLabel =
        stringResource(
            if (useSettings) R.string.notification_open_settings_button
            else R.string.notification_turn_on_short
        )
    val contentIndent = if (largeText) 0.dp else 50.dp
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = notificationPromptBorder(),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("inbox-notification-banner"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!largeText) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(top = 2.dp).size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Column(
                    Modifier.weight(1f).padding(top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        stringResource(R.string.notification_prompt_inbox_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.notification_prompt_inbox_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = dismiss,
                    modifier = Modifier.size(48.dp).testTag("inbox-notification-dismiss"),
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.notification_reply_later),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FilledTonalButton(
                onClick = enableNotifications,
                shape = CircleShape,
                colors = notificationPromptPillColors(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                modifier =
                    Modifier.padding(start = contentIndent, end = 10.dp)
                        .heightIn(min = 48.dp)
                        .testTag("inbox-notification-enable"),
            ) {
                Text(
                    ctaLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (coordinator.settingsUnavailable) {
                Text(
                    stringResource(R.string.notification_open_android_settings_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = contentIndent, end = 10.dp),
                )
            }
        }
    }
}

@Composable
internal fun ConversationNotificationPromptCard(
    coordinator: NotificationPromptCoordinator,
    showSenderAndMessage: Boolean,
    onPermissionChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val motionEnabled = rememberVipiMotionEnabled()
    coordinator.stateRevision
    ObserveNotificationAvailability(coordinator, onPermissionChanged)
    val enableNotifications = rememberNotificationEnableAction(coordinator, onPermissionChanged)
    val prompt = coordinator.activeConversationPrompt
    val showCard = prompt != null && !coordinator.notificationsAllowed
    var lastPrompt by remember { mutableStateOf(prompt) }
    if (showCard) lastPrompt = prompt
    val shownPrompt = if (showCard) prompt else lastPrompt

    AnimatedVisibility(
        visible = !showCard && coordinator.settingsUnavailable && !coordinator.notificationsAllowed,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        Text(
            stringResource(R.string.notification_open_android_settings_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }

    AnimatedVisibility(
        visible = showCard && shownPrompt != null,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        val activePrompt = shownPrompt ?: return@AnimatedVisibility
        val useSettings = shouldOpenNotificationSettings(context, coordinator.permissionAsked)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 2.dp,
            border = notificationPromptBorder(),
            modifier =
                modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("reply-notification-card"),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (!largeText) {
                        Box(Modifier.padding(top = 2.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Icon(
                                    Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.padding(7.dp).size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (activePrompt.isGroup) {
                            val heading =
                                if (activePrompt.title.isNotBlank())
                                    stringResource(
                                        R.string.notification_prompt_group_title,
                                        activePrompt.title,
                                    )
                                else
                                    stringResource(
                                        R.string.notification_prompt_group_title_fallback
                                    )
                            val detail =
                                when {
                                    !showSenderAndMessage ->
                                        stringResource(
                                            R.string.notification_prompt_received_body_private
                                        )
                                    activePrompt.title.isNotBlank() ->
                                        stringResource(
                                            R.string.notification_prompt_group_body,
                                            activePrompt.title,
                                        )
                                    else ->
                                        stringResource(
                                            R.string.notification_prompt_group_body_fallback
                                        )
                                }
                            Text(
                                heading,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (
                            activePrompt.trigger == ConversationPromptTrigger.RECEIVED_MESSAGE
                        ) {
                            val heading =
                                if (activePrompt.title.isNotBlank())
                                    stringResource(
                                        R.string.notification_prompt_received_title,
                                        activePrompt.title,
                                    )
                                else
                                    stringResource(
                                        R.string.notification_prompt_received_title_fallback
                                    )
                            val detail =
                                when {
                                    !showSenderAndMessage ->
                                        stringResource(
                                            R.string.notification_prompt_received_body_private
                                        )
                                    activePrompt.title.isNotBlank() ->
                                        stringResource(
                                            R.string.notification_prompt_received_body,
                                            activePrompt.title,
                                        )
                                    else ->
                                        stringResource(
                                            R.string.notification_prompt_received_body_fallback
                                        )
                                }
                            Text(
                                heading,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val postSendPrompt =
                                if (showSenderAndMessage) R.string.notification_reply_prompt
                                else R.string.notification_reply_prompt_private
                            Text(
                                stringResource(postSendPrompt, activePrompt.title),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(
                        onClick = { coordinator.dismissConversationPrompt(recordCooldown = true) },
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                        modifier =
                            Modifier.heightIn(min = 48.dp).testTag("reply-notification-later"),
                    ) {
                        Text(stringResource(R.string.notification_reply_later))
                    }
                    val actionLabel =
                        when {
                            useSettings -> R.string.notification_open_settings_button
                            !activePrompt.isGroup &&
                                activePrompt.trigger == ConversationPromptTrigger.POST_SEND ->
                                R.string.notification_reply_allow
                            else -> R.string.notification_turn_on_short
                        }
                    FilledTonalButton(
                        onClick = {
                            coordinator.dismissConversationPrompt(recordCooldown = true)
                            enableNotifications()
                        },
                        shape = CircleShape,
                        colors = notificationPromptPillColors(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier =
                            Modifier.heightIn(min = 48.dp).testTag("reply-notification-allow"),
                    ) {
                        Text(stringResource(actionLabel), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (coordinator.settingsUnavailable) {
                    Text(
                        stringResource(R.string.notification_open_android_settings_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
