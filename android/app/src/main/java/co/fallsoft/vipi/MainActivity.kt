package co.fallsoft.vipi

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiApp
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.playInstallReferrer
import co.fallsoft.vipi.chat.LocalAvatarChat
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.debug.PersistenceProbe
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.ui.ConversationWallpaper
import co.fallsoft.vipi.ui.VipiTheme
import co.fallsoft.vipi.ui.VipiThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Thin OS-ABI launcher Activity anchored at `co.fallsoft.vipi.MainActivity` for Play Store
 * shortcuts, OAuth/invite deep links, and external UI qualification. Delegates all UI to [VipiApp].
 */
class MainActivity : ComponentActivity() {
    private val model: VipiModel by viewModels { VipiModel.deferredStartupFactory(application) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        observeCallLockScreenFlags()
        // Consume deep links, notifications, and reminders only on fresh launch (never on
        // configuration-change recreation); new deliveries arrive via onNewIntent.
        // Queue plain Intents (never Activity-capturing lambdas) in VipiModel while hydrating.
        if (savedInstanceState == null) {
            val noBackupDir = applicationContext.noBackupFilesDir
            lifecycleScope.launch(Dispatchers.IO) { ShareInboxStorage.sweepExpired(noBackupDir) }
            dispatchOrQueueCallback(intent)
        }
        lifecycleScope.launch {
            model.initialStateReadyFlow.first { it }
            model.drainStartupIntents().forEach(::handleCallback)
            model.readInstallInvitation { playInstallReferrer(applicationContext) }
        }
        if (BuildConfig.DEBUG)
            PersistenceProbe.start(this, intent.getStringExtra("vipi_storage_probe"))
        if (BuildConfig.DEBUG) {
            when (intent.getStringExtra("vipi_screen")) {
                "welcome" -> model.navigate(Screen.WELCOME)
                "language" -> model.navigate(Screen.LANGUAGE)
                "tutorial" -> {
                    model.navigate(Screen.LANGUAGE)
                    model.openTutorial()
                }
                "home" -> model.navigate(Screen.HOME)
                "translation" -> model.navigate(Screen.LANGUAGE_DOWNLOAD)
            }
        }
        if (BuildConfig.DEBUG) {
            val source = intent.getStringExtra("vipi_source")
            val target = intent.getStringExtra("vipi_target")
            source?.let(model::selectKnown)
            target?.let(model::selectTarget)
        }
        setContent {
            val activeThemeId =
                if (model.initialStateReady) model.spatialShell.meStore.activeTheme.themeId
                else VipiThemeId.MAMBO
            val activeWallpaper =
                if (model.initialStateReady) model.spatialShell.meStore.activeWallpaper
                else ConversationWallpaper.MAMBO
            VipiTheme(
                appearance = model.appearance,
                themeId = activeThemeId,
                wallpaper = activeWallpaper,
            ) {
                CompositionLocalProvider(LocalAvatarChat provides model.chat) { VipiApp(model) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchOrQueueCallback(intent)
    }

    private fun dispatchOrQueueCallback(targetIntent: Intent) {
        if ((targetIntent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        if (targetIntent.getBooleanExtra(EXTRA_CALLBACK_CONSUMED, false)) return
        if (!model.initialStateReady) {
            model.enqueueStartupIntent(targetIntent)
            return
        }
        handleCallback(targetIntent)
    }

    private fun handleCallback(intent: Intent) {
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        if (intent.getBooleanExtra(EXTRA_CALLBACK_CONSUMED, false)) return
        val deletionActive = model.deletion.active
        var consumed = false
        if (intent.action == Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri != null) {
                consumed = true
                val isOAuthCallback = uri.scheme == "co.fallsoft.vipi" && uri.host == "auth"
                if (deletionActive) {
                    if (isOAuthCallback) {
                        lifecycleScope.launch { model.authentication.complete(uri) }
                    }
                } else if (!model.acceptInvitation(uri.toString())) {
                    lifecycleScope.launch { model.authentication.complete(uri) }
                }
            } else {
                val directTarget =
                    intent.getStringExtra(
                        co.fallsoft.vipi.app.ShareDirectShortcuts.EXTRA_DIRECT_SHARE_TARGET_ID
                    )
                if (!directTarget.isNullOrBlank()) {
                    consumed = true
                    if (!deletionActive) {
                        model.shareHost.openLauncherShortcutTarget(model, directTarget)
                    }
                }
            }
        }
        if (intent.action == PushDelivery.ACTION) {
            consumed = true
            if (!deletionActive) {
                model.openNotification(
                    intent.getStringExtra("notification_peer"),
                    intent.getStringExtra("notification_account"),
                    intent.getStringExtra("notification_group"),
                )
            }
        }
        if (intent.action == PushDelivery.ACTION_OPEN_CALL) {
            consumed = true
            intent
                .getStringExtra("notification_call_id")
                ?.takeIf { it.isNotBlank() }
                ?.let { callId -> PushDelivery.clearIncomingCall(applicationContext, callId) }
        }
        if (intent.action == PushDelivery.ACTION_ANSWER_CALL) {
            consumed = true
            intent
                .getStringExtra("notification_call_id")
                ?.takeIf { it.isNotBlank() }
                ?.let { callId ->
                    PushDelivery.clearIncomingCall(applicationContext, callId)
                    if (!deletionActive) {
                        VoiceCallController.ensureInitialized(applicationContext)
                            .requestNotificationAnswer(callId)
                    }
                }
        }
        if (intent.action == MessageReminderWorker.ACTION_OPEN_REMINDER) {
            consumed = true
            if (!deletionActive) {
                model.openReminderNotification(
                    conversationType =
                        intent.getStringExtra(MessageReminderWorker.EXTRA_CONVERSATION_TYPE),
                    targetId = intent.getStringExtra(MessageReminderWorker.EXTRA_TARGET_ID),
                    messageId = intent.getStringExtra(MessageReminderWorker.EXTRA_MESSAGE_ID),
                    account = intent.getStringExtra(MessageReminderWorker.EXTRA_ACCOUNT),
                )
            }
        }
        if (intent.action == co.fallsoft.vipi.app.ShareReceiveActivity.ACTION_HANDLE_STAGED_SHARE) {
            consumed = true
            model.shareHost.handleShareIntent(intent, deletionActive)
        }
        if (consumed) {
            // Mark in place rather than replacing with ACTION_MAIN so callers/ActivityScenario
            // retain the launch intent while preventing duplicate replay.
            intent.putExtra(EXTRA_CALLBACK_CONSUMED, true)
        }
    }

    private fun observeCallLockScreenFlags() {
        val controller = VoiceCallController.ensureInitialized(applicationContext)
        applyCallLockScreenFlags(shouldShowCallOverLockScreen(controller.activeCall?.sessionState))
        lifecycleScope.launch {
            snapshotFlow { shouldShowCallOverLockScreen(controller.activeCall?.sessionState) }
                .distinctUntilChanged()
                .collect(::applyCallLockScreenFlags)
        }
    }

    private fun applyCallLockScreenFlags(showOverLockScreen: Boolean) {
        // Show over keyguard and wake screen strictly while an incoming or active call is live;
        // always clear when the call ends so normal chat stays behind the lock screen.
        setShowWhenLocked(showOverLockScreen)
        setTurnScreenOn(showOverLockScreen)
    }

    companion object {
        private const val EXTRA_CALLBACK_CONSUMED = "co.fallsoft.vipi.EXTRA_CALLBACK_CONSUMED"

        internal fun shouldShowCallOverLockScreen(sessionState: CallSessionState?): Boolean =
            sessionState?.isActiveSession == true
    }
}
