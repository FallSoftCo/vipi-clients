package co.fallsoft.vipi.notifications

import android.Manifest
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

@Composable
internal fun NotificationSetup(
    notificationPrompts: NotificationPromptCoordinator? = null,
    actionRow: @Composable (title: String, value: String, onClick: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var allowed by remember { mutableStateOf(PushDelivery.allowed(context)) }
    var unavailable by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("preferences", 0) }
    var asked by remember { mutableStateOf(prefs.getBoolean("notificationAsked", false)) }
    DisposableEffect(lifecycle, context, notificationPrompts) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowAllowed = PushDelivery.allowed(context)
                if (!allowed && nowAllowed) PushDelivery.request(context, registration = true)
                allowed = nowAllowed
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
