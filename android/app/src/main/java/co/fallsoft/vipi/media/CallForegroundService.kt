package co.fallsoft.vipi.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R

/**
 * Non-exported microphone foreground service keeping active 1:1 E2EE WebRTC voice calls alive when
 * the app moves to the background on Android 12–16.
 */
internal class CallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasMicrophonePermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel(this)
        val notification = buildNotification(this)
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL_ID = "vipi_active_call"
        internal const val NOTIFICATION_ID = 5
        internal const val ACTION_START = "co.fallsoft.vipi.media.CALL_FGS_START"
        internal const val ACTION_STOP = "co.fallsoft.vipi.media.CALL_FGS_STOP"
        private const val ACTION_OPEN_CALL = "co.fallsoft.vipi.OPEN_CALL"

        internal fun hasMicrophonePermission(context: Context): Boolean = runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }
            .getOrDefault(false)

        internal fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel =
                NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.notification_channel_active_call),
                        NotificationManager.IMPORTANCE_LOW,
                    )
                    .apply {
                        setShowBadge(false)
                        lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    }
            manager.createNotificationChannel(channel)
        }

        internal fun buildNotification(context: Context): Notification {
            val launchIntent =
                Intent()
                    .setClassName(context.packageName, "co.fallsoft.vipi.MainActivity")
                    .setAction(ACTION_OPEN_CALL)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending =
                PendingIntent.getActivity(
                    context,
                    NOTIFICATION_ID,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(context.getString(R.string.notification_ongoing_call_title))
                .setContentText(context.getString(R.string.notification_ongoing_call_body))
                .setContentIntent(pending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        fun start(context: Context): Boolean {
            val app = context.applicationContext
            if (!hasMicrophonePermission(app)) return false
            val intent = Intent(app, CallForegroundService::class.java).setAction(ACTION_START)
            return runCatching {
                    ContextCompat.startForegroundService(app, intent)
                    true
                }
                .getOrDefault(false)
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching { app.stopService(Intent(app, CallForegroundService::class.java)) }
        }
    }
}
