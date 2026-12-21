package co.fallsoft.vipi.notifications

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R

internal fun canUseFullScreenCallIntent(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 34) return true
    val manager = context.getSystemService(NotificationManager::class.java) ?: return true
    return manager.canUseFullScreenIntent()
}

internal fun shouldShowFullScreenCallGuidance(
    sdkInt: Int,
    notificationsAllowed: Boolean,
    fullScreenAllowed: Boolean,
    incomingCallAllowed: Boolean = notificationsAllowed,
): Boolean = sdkInt >= 34 && incomingCallAllowed && !fullScreenAllowed

internal fun openFullScreenIntentSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34) {
        val intent =
            Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.fromParts("package", context.packageName, null),
                )
                .apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
        val launched =
            try {
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        if (launched) return true
    }
    return openAndroidNotificationSettings(context)
}

@Composable
internal fun NotificationSetup(
    notificationPrompts: NotificationPromptCoordinator? = null,
    actionRow: @Composable (title: String, value: String, onClick: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var allowed by remember { mutableStateOf(PushDelivery.allowed(context)) }
    var incomingCallAllowed by remember {
        mutableStateOf(PushDelivery.incomingCallAllowed(context))
    }
    var fullScreenAllowed by remember { mutableStateOf(canUseFullScreenCallIntent(context)) }
    var unavailable by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("preferences", 0) }
    var asked by remember { mutableStateOf(prefs.getBoolean("notificationAsked", false)) }
    DisposableEffect(lifecycle, context, notificationPrompts) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowAllowed = PushDelivery.allowed(context)
                if (!allowed && nowAllowed) PushDelivery.request(context, registration = true)
                allowed = nowAllowed
                incomingCallAllowed = PushDelivery.incomingCallAllowed(context)
                fullScreenAllowed = canUseFullScreenCallIntent(context)
                notificationPrompts?.refreshAvailability()
                if (nowAllowed) unavailable = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            allowed = PushDelivery.allowed(context)
            incomingCallAllowed = PushDelivery.incomingCallAllowed(context)
            fullScreenAllowed = canUseFullScreenCallIntent(context)
            notificationPrompts?.onPermissionResult()
            if (allowed) {
                unavailable = false
                PushDelivery.request(context, registration = true)
            }
        }
    actionRow(
        stringResource(R.string.settings_delivery),
        stringResource(if (allowed) R.string.settings_on else R.string.settings_off),
    ) {
        unavailable = false
        if (!shouldOpenNotificationSettings(context, asked)) {
            prefs.edit().putBoolean("notificationAsked", true).apply()
            asked = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!openAndroidNotificationSettings(context)) {
            unavailable = true
        }
    }
    if (
        shouldShowFullScreenCallGuidance(
            Build.VERSION.SDK_INT,
            allowed,
            fullScreenAllowed,
            incomingCallAllowed,
        )
    ) {
        actionRow(
            stringResource(R.string.call_full_screen_settings_title),
            stringResource(R.string.settings_off),
        ) {
            if (!openFullScreenIntentSettings(context)) {
                unavailable = true
            }
        }
        Text(
            stringResource(R.string.call_full_screen_settings_hint),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (unavailable)
        Text(
            stringResource(R.string.notification_open_android_settings_hint),
            style = MaterialTheme.typography.bodySmall,
        )
}

@Composable
internal fun NotificationPrompt(asked: Boolean, unavailable: Boolean, onClick: () -> Unit) {
    Column {
        Text(
            stringResource(R.string.notification_enable_detail),
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = onClick) {
            Text(
                if (asked) stringResource(R.string.notification_settings_button)
                else stringResource(R.string.notification_enable_button)
            )
        }
        if (unavailable)
            Text(
                stringResource(R.string.notification_open_android_settings_hint),
                style = MaterialTheme.typography.bodySmall,
            )
    }
}
