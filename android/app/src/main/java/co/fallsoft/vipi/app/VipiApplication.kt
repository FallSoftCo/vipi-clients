package co.fallsoft.vipi.app

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.UserManager
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.SessionKeepAliveWorker
import co.fallsoft.vipi.chat.ContactAvatarCache
import co.fallsoft.vipi.chat.DrawerThumbnailCache
import co.fallsoft.vipi.immersion.BergamotEnginePool
import co.fallsoft.vipi.immersion.BergamotRuntimeContext
import co.fallsoft.vipi.immersion.IndicXlitNormalizer
import co.fallsoft.vipi.immersion.LocalPhotoVision
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.DeferredAlertWorker
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.NeuralSpeech
import co.fallsoft.vipi.speech.PronunciationDualHeadOnnx
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Process entry point owning Firebase bootstrap, message notification channel creation, and
 * WorkManager upgrade compatibility for persisted `"co.fallsoft.vipi.InboxWorker"` jobs.
 */
class VipiApplication : Application(), Configuration.Provider {
    private val bootstrapScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var debugWorkerFactory: WorkerFactory? = null

    /** Debug-only DI hook for instrumentation tests running against the process WorkManager. */
    internal fun setDebugWorkerFactory(factory: WorkerFactory?) {
        check(BuildConfig.DEBUG)
        debugWorkerFactory = factory
    }

    override val workManagerConfiguration: Configuration
        get() =
            Configuration.Builder()
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ): ListenableWorker? {
                            if (BuildConfig.DEBUG) {
                                debugWorkerFactory
                                    ?.createWorker(appContext, workerClassName, workerParameters)
                                    ?.let {
                                        return it
                                    }
                            }
                            return when (workerClassName) {
                                LEGACY_INBOX_WORKER_CLASS,
                                InboxWorker::class.java.name ->
                                    InboxWorker(appContext, workerParameters)
                                SessionKeepAliveWorker::class.java.name ->
                                    SessionKeepAliveWorker(appContext, workerParameters)
                                MessageReminderWorker::class.java.name ->
                                    MessageReminderWorker(appContext, workerParameters)
                                CallMeReminderWorker::class.java.name ->
                                    CallMeReminderWorker(appContext, workerParameters)
                                DeferredAlertWorker::class.java.name ->
                                    DeferredAlertWorker(appContext, workerParameters)
                                else -> null
                            }
                        }
                    }
                )
                .build()

    override fun onCreate() {
        super.onCreate()
        StrictModeGuard.installIfDebug()
        BergamotRuntimeContext.init(this)
        if (BuildConfig.FIREBASE_CONFIGURED && FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .build(),
            )
        }
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.deleteNotificationChannel(PushDelivery.LEGACY_CHANNEL)
        notifications.createNotificationChannel(
            NotificationChannel(
                    PushDelivery.CHANNEL,
                    getString(R.string.notification_channel_messages),
                    NotificationManager.IMPORTANCE_HIGH,
                )
                .apply {
                    description = getString(R.string.notification_channel_description)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
        )
        PushDelivery.ensureIncomingCallChannel(this)
        co.fallsoft.vipi.notifications.NotificationTaxonomy.ensureTypedChannels(this)
        CustomSoundChannelManager.ensureDefaultSlotChannels(this)
        val keepAliveEpoch = SessionKeepAliveWorker.currentScheduleEpoch()
        bootstrapScope.launch {
            if (
                getSystemService(UserManager::class.java)?.isUserUnlocked != false &&
                    Authentication.hasPersistedSession(this@VipiApplication)
            ) {
                SessionKeepAliveWorker.ensureScheduledIfUnchanged(
                    this@VipiApplication,
                    keepAliveEpoch,
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            LocalPhotoVision.evictAsync()
            BergamotEnginePool.evictAsync()
            IndicXlitNormalizer.evictAll()
            DrawerThumbnailCache.clear()
            ContactAvatarCache.clear()
            NeuralSpeech.clear()
            PronunciationDualHeadOnnx.clear()
            co.fallsoft.vipi.speech.PronunciationHeadCOnnx.clear()
            NativePronunciationStore.evictInMemoryBucketReaders()
        }
    }

    private companion object {
        const val LEGACY_INBOX_WORKER_CLASS = "co.fallsoft.vipi.InboxWorker"
    }
}
