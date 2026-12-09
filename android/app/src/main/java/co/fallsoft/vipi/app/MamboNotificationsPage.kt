package co.fallsoft.vipi.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.ui.VipiMark

@Composable
internal fun MamboNotificationsPage(onFinish: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context) { context.getSharedPreferences("preferences", 0) }
    var allowed by remember(context) { mutableStateOf(PushDelivery.allowed(context)) }
    var asked by remember(prefs) { mutableStateOf(prefs.getBoolean("notificationAsked", false)) }
    var declined by remember { mutableStateOf(false) }
    var settingsUnavailable by remember { mutableStateOf(false) }

    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowAllowed = PushDelivery.allowed(context)
                if (!allowed && nowAllowed) {
                    PushDelivery.request(context, registration = true)
                }
                allowed = nowAllowed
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
            if (granted) {
                declined = false
                PushDelivery.request(context, registration = true)
                onFinish()
            } else {
                declined = true
            }
        }

    fun requestNotifications() {
        settingsUnavailable = false
        if (Build.VERSION.SDK_INT >= 33 && !PushDelivery.permissionGranted(context) && !asked) {
            prefs.edit { putBoolean("notificationAsked", true) }
            asked = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
                .onFailure { settingsUnavailable = true }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            OnboardingCopy(
                stringResource(R.string.mambo_notifications_heading),
                stringResource(R.string.mambo_notifications_detail),
                titleTag = "mambo-notifications-title",
            )
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border =
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VipiMark(36)
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            stringResource(R.string.settings_sample_sender),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stringResource(R.string.settings_sample_message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (allowed) {
                Row(
                    Modifier.testTag("mambo-notifications-enabled"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        stringResource(R.string.mambo_notifications_enabled),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (declined) {
                Text(
                    stringResource(R.string.mambo_notifications_denied),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (settingsUnavailable) {
                Text(
                    stringResource(R.string.notification_open_android_settings_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "${stringResource(R.string.mambo_notifications_privacy_note)} ${stringResource(R.string.mambo_encryption)}",
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
        }
        if (allowed) {
            Button(
                onClick = onFinish,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("mambo-start"),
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
                !(Build.VERSION.SDK_INT >= 33 && !PushDelivery.permissionGranted(context) && !asked)
            Button(
                onClick = ::requestNotifications,
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 56.dp)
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
                onClick = onFinish,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("mambo-start"),
            ) {
                Text(
                    stringResource(R.string.notification_reply_later),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
