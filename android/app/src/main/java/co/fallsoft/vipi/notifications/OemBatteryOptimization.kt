package co.fallsoft.vipi.notifications

import android.app.Activity
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import co.fallsoft.vipi.R

internal interface OemBatteryStore {
    fun getString(key: String): String?

    fun putString(key: String, value: String)

    fun getLong(key: String, defaultValue: Long): Long

    fun putLong(key: String, value: Long)
}

internal class SharedPreferencesOemBatteryStore(private val prefs: SharedPreferences) :
    OemBatteryStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit { putString(key, value) }
    }

    override fun getLong(key: String, defaultValue: Long): Long = prefs.getLong(key, defaultValue)

    override fun putLong(key: String, value: Long) {
        prefs.edit { putLong(key, value) }
    }
}

/**
 * Tracks retried/aged background push recoveries and only surfaces calm OEM battery-optimization
 * guidance after at least 3 distinct aged recoveries spanning at least 24 hours. Zero false nags
 * for healthy devices, tunnel bursts, users without notification permission, or exempted apps.
 */
internal class OemBatteryRecoveryTracker(
    private val store: OemBatteryStore,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    constructor(
        context: Context,
        nowMs: () -> Long = System::currentTimeMillis,
    ) : this(
        store =
            SharedPreferencesOemBatteryStore(
                context.applicationContext.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            ),
        nowMs = nowMs,
    )

    var revision by mutableIntStateOf(0)
        private set

    private fun readTimestamps(now: Long): List<Long> {
        val raw = store.getString(KEY_TIMESTAMPS).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { ts -> ts > 0L && ts <= now && (now - ts) <= WINDOW_MS }
            .sorted()
            .takeLast(MAX_TIMESTAMPS)
    }

    private fun writeTimestamps(items: List<Long>) {
        store.putString(KEY_TIMESTAMPS, items.takeLast(MAX_TIMESTAMPS).joinToString(","))
    }

    private fun isDismissed(now: Long): Boolean {
        val dismissedAt = store.getLong(KEY_DISMISSED_AT, 0L)
        if (dismissedAt <= 0L) return false
        val elapsed = now - dismissedAt
        // Treat negative clock skew as expired so guidance can never lock out permanently.
        return elapsed in 0 until DISMISS_COOLDOWN_MS
    }

    fun recordAgedRecovery(
        notificationsAllowed: Boolean,
        ignoringBatteryOptimizations: Boolean,
    ): Boolean {
        if (!notificationsAllowed || ignoringBatteryOptimizations) return false
        val now = nowMs()
        val existing = readTimestamps(now)
        val last = existing.lastOrNull()
        if (last != null && (now - last) < MIN_RECOVERY_GAP_MS) {
            writeTimestamps(existing)
            return false
        }
        writeTimestamps(existing + now)
        revision++
        return true
    }

    fun shouldShow(notificationsAllowed: Boolean, ignoringBatteryOptimizations: Boolean): Boolean {
        revision
        if (!notificationsAllowed || ignoringBatteryOptimizations) return false
        val now = nowMs()
        if (isDismissed(now)) return false
        val valid = readTimestamps(now)
        if (valid.size < MIN_AGED_RECOVERIES) return false
        return (valid.last() - valid.first()) >= MIN_SPAN_MS
    }

    fun dismiss() {
        store.putLong(KEY_DISMISSED_AT, nowMs())
        revision++
    }

    companion object {
        const val MIN_AGED_RECOVERIES = 3
        const val MIN_SPAN_MS = 24L * 60 * 60 * 1000L
        const val MIN_RECOVERY_GAP_MS = 60L * 60 * 1000L
        const val WINDOW_MS = 7L * 24 * 60 * 60 * 1000L
        const val DISMISS_COOLDOWN_MS = 30L * 24 * 60 * 60 * 1000L
        private const val MAX_TIMESTAMPS = 16
        private const val KEY_TIMESTAMPS = "oemBatteryRecoveryTimestamps"
        private const val KEY_DISMISSED_AT = "oemBatteryGuidanceDismissedAt"
    }
}

internal object OemBatteryOptimization {
    /**
     * Only treat a background inbox run as battery-delayed when queue age reaches at least 10 min
     * (filtering out brief subway/elevator/502 retries), OR when the OS explicitly reports
     * background restriction / `RARE`+ standby bucketing on a retried worker run.
     */
    const val AGED_ENQUEUE_DELAY_MS = 10L * 60 * 1000L

    internal fun shouldRecordAgedBatteryRecovery(
        hasTestConfig: Boolean,
        outcomeComplete: Boolean,
        isOutboxRetry: Boolean,
        notificationsAllowed: Boolean,
        ignoringBatteryOptimizations: Boolean,
        enqueuedAtMs: Long,
        completedAtMs: Long,
        systemBackgroundRestricted: Boolean,
        runAttemptCount: Int,
    ): Boolean {
        if (hasTestConfig || !outcomeComplete || isOutboxRetry) return false
        if (!notificationsAllowed || ignoringBatteryOptimizations) return false
        val agedByQueueDelay =
            enqueuedAtMs > 0L &&
                completedAtMs > enqueuedAtMs &&
                (completedAtMs - enqueuedAtMs) >= AGED_ENQUEUE_DELAY_MS
        val restrictedDelayedRun = systemBackgroundRestricted && runAttemptCount >= 1
        return agedByQueueDelay || restrictedDelayedRun
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        context
            .getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
        .getOrDefault(true)

    fun isSystemBackgroundRestricted(context: Context): Boolean = runCatching {
        val app = context.applicationContext
        val am = app.getSystemService(ActivityManager::class.java)
        if (am?.isBackgroundRestricted == true) return@runCatching true
        val usm = app.getSystemService(UsageStatsManager::class.java)
        val bucket = usm?.appStandbyBucket ?: UsageStatsManager.STANDBY_BUCKET_ACTIVE
        bucket >= UsageStatsManager.STANDBY_BUCKET_RARE
    }
        .getOrDefault(false)

    fun recordAgedRecoveryIfEligible(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        notificationsAllowed: Boolean? = null,
        ignoringBatteryOptimizations: Boolean? = null,
    ) {
        val app = context.applicationContext
        val tracker = OemBatteryRecoveryTracker(app, nowMs = { nowMs })
        val allowed =
            notificationsAllowed ?: runCatching { PushDelivery.allowed(app) }.getOrDefault(false)
        val ignoring = ignoringBatteryOptimizations ?: isIgnoringBatteryOptimizations(app)
        tracker.recordAgedRecovery(
            notificationsAllowed = allowed,
            ignoringBatteryOptimizations = ignoring,
        )
    }

    private fun Context.findActivity(): Activity? =
        generateSequence(this) {
                (it as? ContextWrapper)?.baseContext?.takeIf { next -> next !== it }
            }
            .filterIsInstance<Activity>()
            .firstOrNull()

    /**
     * Opens the system battery-optimization list without requesting the restricted
     * `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission; falls back to app details settings.
     */
    fun openSettings(context: Context): Boolean {
        val needsNewTask = context.findActivity() == null
        val batteryIntent =
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        if (runCatching { context.startActivity(batteryIntent) }.isSuccess) return true
        val detailsIntent =
            Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
                .apply { if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return runCatching { context.startActivity(detailsIntent) }.isSuccess
    }
}

@Composable
internal fun OemBatteryGuidanceBanner(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("oem-battery-guidance-banner"),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 14.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(top = 2.dp).size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.BatteryAlert,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).padding(top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.battery_guidance_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.battery_guidance_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("oem-battery-guidance-dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.battery_guidance_dismiss),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FilledTonalButton(
                onClick = { OemBatteryOptimization.openSettings(context) },
                shape = CircleShape,
                colors =
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                modifier =
                    Modifier.padding(start = 50.dp, end = 10.dp)
                        .heightIn(min = 48.dp)
                        .testTag("oem-battery-guidance-action"),
            ) {
                Text(
                    text = stringResource(R.string.battery_guidance_action),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
