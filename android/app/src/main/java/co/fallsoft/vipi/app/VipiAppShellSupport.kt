package co.fallsoft.vipi.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallForegroundService
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.OutboxNetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure suppression check for foreground-on-other-screen in-app message banners: returns `true`
 * whenever the incoming message targets a conversation other than the one actively open on screen.
 */
internal fun shouldDisplayInAppBanner(
    currentScreen: Screen,
    selectedPeer: java.util.UUID?,
    activeGroupId: java.util.UUID?,
    incoming: ConversationRef,
    voiceCallActive: Boolean,
): Boolean {
    if (voiceCallActive) return false
    if (
        currentScreen in
            setOf(
                Screen.WELCOME,
                Screen.LANGUAGE,
                Screen.TUTORIAL,
                Screen.ACCOUNT,
                Screen.PROFILE,
                Screen.DELETE_ACCOUNT,
            )
    ) {
        return false
    }
    return when (incoming) {
        is ConversationRef.Direct ->
            !(currentScreen == Screen.CONVERSATION && selectedPeer == incoming.peer)
        is ConversationRef.Group ->
            !(currentScreen == Screen.GROUPS && activeGroupId == incoming.groupID)
    }
}

@Composable
internal fun VipiForegroundLifecycleBridge(
    model: VipiModel,
    lifecycle: Lifecycle,
    syncScope: CoroutineScope,
    voiceCalls: VoiceCallController,
) {
    val activeVoiceCallSession = voiceCalls.activeCall?.sessionState?.isActiveSession == true
    var activeForegroundEvents by remember { mutableStateOf<ForegroundInboxEvents?>(null) }

    DisposableEffect(
        lifecycle,
        model.chat,
        model.chat?.ready,
        model.chat?.needsReauthentication,
        model.authentication.userID,
    ) {
        val appContext = model.getApplication<android.app.Application>().applicationContext
        val chat = model.chat
        val events =
            chat
                ?.takeIf {
                    it.ready &&
                        !it.needsReauthentication &&
                        it.userID == model.authentication.userID
                }
                ?.let { model.foregroundEvents(syncScope, it) }
        activeForegroundEvents = events

        fun isScreenInteractive(): Boolean =
            runCatching { appContext.getSystemService(PowerManager::class.java)?.isInteractive }
                .getOrNull() ?: true

        fun applyVisibility(visible: Boolean) {
            PushDelivery.setActivityVisible(visible)
            if (visible) {
                events?.start()
            } else if (voiceCalls.activeCall?.sessionState?.isActiveSession != true) {
                events?.stop()
            }
        }

        fun ensureCallForegroundServiceIfNeeded() {
            val active = voiceCalls.activeCall ?: return
            if (
                active.sessionState.isActiveSession &&
                    active.sessionState != CallSessionState.INCOMING_RINGING &&
                    !CallForegroundService.isRunning
            ) {
                CallForegroundService.start(appContext)
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    applyVisibility(isScreenInteractive())
                    ensureCallForegroundServiceIfNeeded()
                }
                Lifecycle.Event.ON_STOP -> applyVisibility(false)
                else -> Unit
            }
        }
        val screenReceiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_SCREEN_OFF -> applyVisibility(false)
                        Intent.ACTION_USER_PRESENT,
                        Intent.ACTION_SCREEN_ON -> {
                            val started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                            if (started && isScreenInteractive()) {
                                applyVisibility(true)
                            }
                        }
                    }
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        lifecycle.addObserver(observer)

        val networkMonitor =
            chat
                ?.takeIf {
                    it.ready &&
                        !it.needsReauthentication &&
                        it.userID == model.authentication.userID
                }
                ?.let { activeChat ->
                    OutboxNetworkMonitor.create(appContext) {
                            syncScope.launch {
                                if (
                                    !activeChat.isSessionClosed &&
                                        activeChat.ready &&
                                        !activeChat.needsReauthentication &&
                                        activeChat.userID == model.authentication.userID
                                ) {
                                    if (CellRoutingStore.getActivePinnedUrl() == null) {
                                        co.fallsoft.vipi.chat.refreshHomeCellAffinityBestEffort(
                                            activeChat
                                        )
                                    }
                                    activeChat.requestSynchronize()
                                    activeChat.groups?.onReconnected()
                                }
                            }
                        }
                        ?.also { it.start() }
                }
        val initiallyStarted = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val initiallyVisible = initiallyStarted && isScreenInteractive()
        PushDelivery.setActivityVisible(initiallyVisible)
        if (initiallyVisible || voiceCalls.activeCall?.sessionState?.isActiveSession == true) {
            events?.start()
        }

        onDispose {
            PushDelivery.setActivityVisible(false)
            lifecycle.removeObserver(observer)
            runCatching { appContext.unregisterReceiver(screenReceiver) }
            networkMonitor?.close()
            if (activeForegroundEvents === events) activeForegroundEvents = null
            events?.close()
        }
    }

    LaunchedEffect(activeVoiceCallSession, activeForegroundEvents) {
        if (
            !activeVoiceCallSession &&
                (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                    !PushDelivery.isUiActivelyVisible(model.getApplication()))
        ) {
            activeForegroundEvents?.stop()
        }
    }
}

@androidx.annotation.StringRes
internal fun groupInvitePreviewDetailRes(isFull: Boolean, instantJoin: Boolean): Int =
    when {
        isFull -> R.string.group_invite_link_full
        instantJoin -> R.string.group_invite_link_join_instant_detail
        else -> R.string.group_invite_link_join_detail
    }

internal fun dismissInvitationErrorOnOutsideTap(model: VipiModel, isRetryable: Boolean) {
    model.dismissInvitationError(discard = false, deferRetry = isRetryable)
}

@Composable
internal fun VipiInvitationDialogs(model: VipiModel) {
    val joinScope = rememberCoroutineScope()
    model.pendingGroupJoin?.let { pending ->
        val preview = pending.preview
        val isFull = preview.memberCount >= preview.maxMembers
        AlertDialog(
            onDismissRequest = { if (!model.joiningGroupByLink) model.cancelGroupInviteJoin() },
            title = { Text(preview.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(
                            R.string.group_invite_link_preview_meta,
                            preview.inviter.displayName,
                            preview.inviter.username,
                            preview.memberCount,
                            preview.maxMembers,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(
                            groupInvitePreviewDetailRes(
                                isFull = isFull,
                                instantJoin = preview.instantJoin,
                            )
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                if (isFull) {
                    TextButton(onClick = { model.cancelGroupInviteJoin() }) {
                        Text(stringResource(android.R.string.ok))
                    }
                } else {
                    TextButton(
                        enabled = !model.joiningGroupByLink,
                        onClick = { joinScope.launch { model.confirmGroupInviteJoin() } },
                    ) {
                        Text(stringResource(R.string.group_field_join))
                    }
                }
            },
            dismissButton = {
                if (!isFull) {
                    TextButton(
                        enabled = !model.joiningGroupByLink,
                        onClick = { model.cancelGroupInviteJoin() },
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            },
        )
    }
    model.invitationStatus?.let { statusRes ->
        AlertDialog(
            onDismissRequest = { model.dismissInvitationStatus() },
            title = { Text(stringResource(R.string.group_invite_link_pending_title)) },
            text = { Text(stringResource(statusRes)) },
            confirmButton = {
                TextButton(onClick = { model.dismissInvitationStatus() }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
    model.invitationError?.let { error ->
        val retry = error == R.string.invitation_try_again
        AlertDialog(
            onDismissRequest = { dismissInvitationErrorOnOutsideTap(model, isRetryable = retry) },
            title = { Text(stringResource(R.string.nav_invite)) },
            text = { Text(stringResource(error)) },
            confirmButton = {
                TextButton(onClick = { model.dismissInvitationError(discard = false) }) {
                    Text(
                        stringResource(
                            if (retry) R.string.invitation_retry else android.R.string.ok
                        )
                    )
                }
            },
            dismissButton = {
                if (retry)
                    TextButton(onClick = { model.dismissInvitationError(discard = true) }) {
                        Text(stringResource(android.R.string.cancel))
                    }
            },
        )
    }
}

@Composable
internal fun InAppMessageBannerHost(
    model: VipiModel,
    voiceCalls: VoiceCallController,
    modifier: Modifier = Modifier,
) {
    val activeChat = model.chat
    var banner by remember(activeChat) { mutableStateOf<ChatSession.IncomingBannerMessage?>(null) }

    DisposableEffect(activeChat) {
        val observerKey = Any()
        activeChat?.observeIncomingBannerMessages(observerKey) { incoming ->
            val callActive = voiceCalls.activeCall?.sessionState?.isActiveSession == true
            if (
                shouldDisplayInAppBanner(
                    currentScreen = model.screen,
                    selectedPeer = model.selectedPeer,
                    activeGroupId = activeChat.activeGroupId,
                    incoming = incoming.conversation,
                    voiceCallActive = callActive,
                )
            ) {
                banner = incoming
            }
        }
        onDispose { activeChat?.removeIncomingBannerObserver(observerKey) }
    }

    LaunchedEffect(banner?.messageId) {
        if (banner != null) {
            delay(4_500L)
            banner = null
        }
    }

    LaunchedEffect(model.screen, model.selectedPeer, activeChat?.activeGroupId) {
        val current = banner ?: return@LaunchedEffect
        val callActive = voiceCalls.activeCall?.sessionState?.isActiveSession == true
        if (
            !shouldDisplayInAppBanner(
                currentScreen = model.screen,
                selectedPeer = model.selectedPeer,
                activeGroupId = activeChat?.activeGroupId,
                incoming = current.conversation,
                voiceCallActive = callActive,
            )
        ) {
            banner = null
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = banner != null,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            val current = banner ?: return@AnimatedVisibility
            InAppMessageBannerCard(
                message = current,
                onOpen = {
                    banner = null
                    when (val ref = current.conversation) {
                        is ConversationRef.Direct -> model.openConversation(ref.peer)
                        is ConversationRef.Group -> model.openGroupFromBanner(ref.groupID)
                    }
                },
                onDismiss = { banner = null },
            )
        }
    }
}

@Composable
internal fun InAppMessageBannerCard(
    message: ChatSession.IncomingBannerMessage,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bodyText =
        when {
            message.preview != null && message.senderName != null ->
                "${message.senderName}: ${message.preview}"
            message.preview != null -> message.preview
            else -> stringResource(R.string.notification_new_message_body)
        }
    Surface(
        modifier =
            Modifier.widthIn(max = 520.dp)
                .fillMaxWidth()
                .testTag("in-app-message-banner")
                .clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = message.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("in-app-message-banner-dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(android.R.string.cancel),
                )
            }
        }
    }
}
