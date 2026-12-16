package co.fallsoft.vipi.media

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import co.fallsoft.vipi.R

/**
 * Non-exported microphone foreground service keeping active 1:1 E2EE WebRTC voice calls alive when
 * the app moves to the background on Android 12–16.
 */
internal class CallForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val stopRequested =
            synchronized(stateLock) {
                startForegroundPending = false
                pendingStop || intent?.action == ACTION_STOP
            }
        ensureChannel(this)
        val notification = buildNotification(this)
        val startedForeground =
            if (hasMicrophonePermission(this)) {
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                    )
                    true
                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            } else {
                // Honor the startForegroundService() contract before stopping so rapid permission
                // revocation or start/stop races never trigger ForegroundServiceDidNotStartInTime.
                runCatching {
                        startForeground(NOTIFICATION_ID, notification)
                        true
                    }
                    .getOrDefault(false)
            }
        if (stopRequested || !startedForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        synchronized(stateLock) {
            if (pendingStop) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf(startId)
                return START_NOT_STICKY
            }
            runningInstance = this
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        synchronized(stateLock) {
            if (runningInstance === this) runningInstance = null
            startForegroundPending = false
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL_ID = "vipi_active_call"
        internal const val NOTIFICATION_ID = 5
        internal const val ACTION_START = "co.fallsoft.vipi.media.CALL_FGS_START"
        internal const val ACTION_STOP = "co.fallsoft.vipi.media.CALL_FGS_STOP"
        private const val ACTION_OPEN_CALL = "co.fallsoft.vipi.OPEN_CALL"
        private val stateLock = Any()
        @Volatile private var pendingStop = false
        @Volatile private var startForegroundPending = false
        @Volatile private var runningInstance: CallForegroundService? = null

        internal val isRunning: Boolean
            get() = synchronized(stateLock) { runningInstance != null }

        internal fun hasMicrophonePermission(context: Context): Boolean = runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }
            .getOrDefault(false)

        internal fun isForegroundStartEligible(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 31) return true
            val lifecycleForeground = runCatching {
                ProcessLifecycleOwner.get()
                    .lifecycle
                    .currentState
                    .isAtLeast(Lifecycle.State.STARTED)
            }
                .getOrDefault(false)
            if (lifecycleForeground) return true
            return runCatching {
                    val info = ActivityManager.RunningAppProcessInfo()
                    ActivityManager.getMyMemoryState(info)
                    info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                }
                .getOrDefault(false)
        }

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
            if (!hasMicrophonePermission(app) || !isForegroundStartEligible(app)) return false
            val intent = Intent(app, CallForegroundService::class.java).setAction(ACTION_START)
            synchronized(stateLock) {
                pendingStop = false
                startForegroundPending = true
            }
            return try {
                ContextCompat.startForegroundService(app, intent)
                true
            } catch (_: SecurityException) {
                synchronized(stateLock) { startForegroundPending = false }
                false
            } catch (_: Exception) {
                synchronized(stateLock) { startForegroundPending = false }
                false
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            val instanceToStop: CallForegroundService?
            val inFlightStart: Boolean
            synchronized(stateLock) {
                pendingStop = true
                instanceToStop = runningInstance
                inFlightStart = startForegroundPending
            }
            if (instanceToStop != null) {
                runCatching {
                    instanceToStop.stopForeground(STOP_FOREGROUND_REMOVE)
                    instanceToStop.stopSelf()
                }
            } else if (!inFlightStart) {
                runCatching { app.stopService(Intent(app, CallForegroundService::class.java)) }
            }
            // When inFlightStart == true, let onStartCommand honor startForeground() first, observe
            // pendingStop == true, and immediately stopSelf() without triggering FGS timeout crash.
        }
    }
}
