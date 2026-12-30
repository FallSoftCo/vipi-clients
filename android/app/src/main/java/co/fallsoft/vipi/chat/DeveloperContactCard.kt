package co.fallsoft.vipi.chat

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.NotificationPromptSurface
import co.fallsoft.vipi.notifications.rememberNotificationPromptRowState
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiErrorContext
import co.fallsoft.vipi.transport.VipiErrorCopy
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val PREF_DEVELOPER_ROW_DISMISSED = "developerInboxRowDismissed"
internal const val PREF_PROFILE_ROW_DISMISSED = "profileSetupInboxRowDismissed"

/** Pure visibility policy for the unified chat-style inbox helper rows. */
internal object InboxPromptVisibilityPolicy {
    fun hasCustomizedProfileOrCharacter(
        mirrorIdentityRevision: Long,
        hasCompletedMeSetup: Boolean,
    ): Boolean = mirrorIdentityRevision >= 2L || hasCompletedMeSetup

    fun shouldShowFindFriendRow(
        canCompose: Boolean,
        hasFriendChats: Boolean,
        searchActive: Boolean,
    ): Boolean = canCompose && !hasFriendChats && !searchActive

    fun shouldShowDeveloperRow(
        canCompose: Boolean,
        dismissed: Boolean,
        developerEligible: Boolean,
        searchActive: Boolean,
        selectMode: Boolean,
    ): Boolean = canCompose && !dismissed && developerEligible && !searchActive && !selectMode

    fun shouldShowProfileSetupRow(
        canCompose: Boolean,
        dismissed: Boolean,
        hasCustomizedProfile: Boolean,
        hasProfileDestination: Boolean,
        searchActive: Boolean,
        selectMode: Boolean,
    ): Boolean =
        canCompose &&
            !dismissed &&
            !hasCustomizedProfile &&
            hasProfileDestination &&
            !searchActive &&
            !selectMode

    fun shouldShowNotificationRow(
        notificationEligible: Boolean,
        searchActive: Boolean,
        selectMode: Boolean,
    ): Boolean = notificationEligible && !searchActive && !selectMode
}

/** Shared launch/state holder for the normal E2EE `@rjuniyer` lookup across inbox & onboarding. */
internal class DeveloperContactLauncher(
    val busy: Boolean,
    val error: String?,
    val start: () -> Unit,
    val clearError: () -> Unit = {},
)

@Composable
internal fun rememberDeveloperContactLauncher(
    model: VipiModel,
    chat: ChatSession?,
    enabled: Boolean = true,
    isOriginActive: () -> Boolean = { true },
    onUnavailableSignedOut: (() -> Unit)? = null,
    onUnavailableSignedIn: (() -> Unit)? = null,
): DeveloperContactLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOriginActive by rememberUpdatedState(isOriginActive)
    var busy by remember(chat) { mutableStateOf(false) }
    var error by remember(chat) { mutableStateOf<String?>(null) }
    val start: () -> Unit = {
        if (!busy) {
            if (chat == null || !enabled) {
                model.pendingDeveloperChat = true
                if (model.authentication.userID == null) onUnavailableSignedOut?.invoke()
                else onUnavailableSignedIn?.invoke()
            } else {
                busy = true
                error = null
                val startedUser = chat.userID
                val startedScreen = model.screen
                scope.launch {
                    fun current() =
                        model.chat === chat &&
                            model.authentication.userID == startedUser &&
                            chat.ready &&
                            !chat.needsReauthentication &&
                            model.screen == startedScreen &&
                            latestOriginActive()
                    try {
                        val person = chat.find(DeveloperContactPolicy.HANDLE)
                        if (!current()) return@launch
                        if (person.id in chat.blockedPeers) {
                            error = context.getString(R.string.developer_contact_blocked)
                        } else {
                            model.openConversation(person.id)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        if (current()) {
                            error = DeveloperContactPolicy.errorMessage(context, failure)
                        }
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
    return DeveloperContactLauncher(
        busy = busy,
        error = error,
        start = start,
        clearError = { error = null },
    )
}

internal fun hasActiveFriendInvitation(model: VipiModel): Boolean =
    model.invitationUsername != null || model.pendingInvitation != null

internal fun shouldShowPopulatedDeveloperError(hasRows: Boolean, developerError: String?): Boolean =
    hasRows && !developerError.isNullOrBlank()

@Composable
internal fun DeveloperContactErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, vipiDestructiveTextColor().copy(alpha = 0.45f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("developer-contact-error-banner"),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = vipiDestructiveTextColor(),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.battery_guidance_dismiss),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal data class EmptyInboxUiState(
    val canCompose: Boolean,
    val developerBusy: Boolean,
    val developerError: String?,
    val showDeveloperRow: Boolean,
    val showProfileSetupRow: Boolean,
    val showNotificationRow: Boolean,
    val ready: Boolean,
    val newChatLabel: String,
)

internal data class EmptyInboxActions(
    val onNewChat: () -> Unit,
    val onStartDeveloperChat: () -> Unit,
    val onDismissDeveloperRow: () -> Unit,
    val onOpenProfileSetup: (() -> Unit)?,
    val onDismissProfileRow: () -> Unit,
)

/**
 * Pure policy governing the developer-first dismissible inbox row and clean clipboard/BiDi handle
 * formatting (1:1 parity with iOS `DeveloperContactPolicy`).
 */
internal object DeveloperContactPolicy {
    const val HANDLE = "rjuniyer"
    private const val LTR_ISOLATE = '\u2066'
    private const val POP_DIRECTIONAL_ISOLATE = '\u2069'

    private fun trimUnicodeWhitespace(raw: String): String = raw.trim {
        it.isWhitespace() || Character.isSpaceChar(it)
    }

    /** Returns a clean `"@username"` with zero BiDi isolates for clipboard copy & lookup paste. */
    fun copyableHandle(username: String?): String? {
        if (username == null) return null
        val trimmed = trimUnicodeWhitespace(username)
        val bare = if (trimmed.startsWith("@")) trimmed.drop(1) else trimmed
        if (bare.isEmpty()) return null
        return "@$bare"
    }

    /** Returns an LTR-isolated `"⁦@username⁩"` safe for display inside Arabic/RTL layouts. */
    fun displayHandle(username: String?): String {
        val clean = copyableHandle(username) ?: return ""
        return "$LTR_ISOLATE$clean$POP_DIRECTIONAL_ISOLATE"
    }

    fun matchesHandle(username: String?): Boolean {
        val clean = copyableHandle(username) ?: return false
        return clean.drop(1).lowercase(Locale.ROOT) == HANDLE
    }

    fun shouldShow(
        ownUsername: String?,
        contacts: Collection<ChatProfile>,
        threadPeerIDs: Set<UUID> = emptySet(),
        blockedPeers: Set<UUID> = emptySet(),
        importedPeers: Map<UUID, String?> = emptyMap(),
        hasPendingInvitation: Boolean = false,
    ): Boolean {
        if (hasPendingInvitation) return false
        if (matchesHandle(ownUsername)) return false
        if (contacts.any { matchesHandle(it.username) }) return false
        val matchingImportedIds =
            importedPeers.entries.mapNotNull { (id, username) ->
                if (matchesHandle(username)) id else null
            }
        if (matchingImportedIds.any { it in threadPeerIDs || it in blockedPeers }) return false
        return true
    }

    fun shouldShow(chat: ChatSession?, hasPendingInvitation: Boolean = false): Boolean {
        if (chat == null) return !hasPendingInvitation
        return shouldShow(
            ownUsername = chat.profile?.username,
            contacts = chat.contacts.values,
            threadPeerIDs = chat.threads.mapTo(HashSet()) { it.peer },
            blockedPeers = chat.blockedPeers,
            importedPeers = chat.importedUsernames,
            hasPendingInvitation = hasPendingInvitation,
        )
    }

    fun errorMessage(context: Context?, failure: Throwable?): String {
        if (failure is ServiceFailure) {
            when {
                failure.status == 404 || failure.code == "person_not_found" ->
                    return context?.getString(R.string.developer_contact_not_found)
                        ?: "Couldn’t find the developer account right now. You can try again later."
                failure.code == "own_username" ->
                    return context?.getString(R.string.developer_contact_own_account)
                        ?: "That’s your own account."
                failure.code == "contact_blocked" ->
                    return context?.getString(R.string.developer_contact_blocked)
                        ?: "Unblock the developer in Settings to start a chat."
                else ->
                    VipiErrorCopy.descriptor(failure, VipiErrorContext.DIRECT)?.let {
                        return it.resolve(context)
                    }
            }
        }
        return context?.getString(R.string.developer_contact_offline)
            ?: "You appear to be offline. Check your connection and try again to reach the developer."
    }
}

/**
 * Unified chat-style helper row matching normal [InboxRow] geometry (54dp leading circle, 14dp gap,
 * 18sp title + crisp single-line 16sp subtitle, optional subtle dismiss `×`) with zero boxed card
 * chrome.
 */
@Composable
internal fun InboxPromptRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    rowTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    enabled: Boolean = !busy,
    errorMessage: String? = null,
    dismissTag: String? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(rowTag)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = 80.dp)
                .padding(
                    start = 16.dp,
                    top = 11.dp,
                    end = if (onDismiss != null) 4.dp else 16.dp,
                    bottom = 11.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.size(54.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                fontSize = 18.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (largeText) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (largeText) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = vipiDestructiveTextColor(),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        if (onDismiss != null) {
            IconButton(
                onClick = onDismiss,
                modifier =
                    Modifier.size(48.dp)
                        .then(if (dismissTag != null) Modifier.testTag(dismissTag) else Modifier),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.battery_guidance_dismiss),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
internal fun InboxFindFriendRow(
    enabled: Boolean,
    title: String = stringResource(R.string.inbox_row_find_friend_title),
    subtitle: String = stringResource(R.string.inbox_row_find_friend_subtitle),
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    InboxPromptRow(
        title = title,
        subtitle = subtitle,
        icon = Icons.Outlined.PersonAdd,
        rowTag = "inbox-empty-find-friend",
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
internal fun InboxDeveloperRow(
    busy: Boolean,
    errorMessage: String?,
    onStartChat: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InboxPromptRow(
        title = stringResource(R.string.developer_contact_title),
        subtitle = stringResource(R.string.developer_contact_subtitle),
        icon = Icons.Outlined.Forum,
        rowTag = "developer-contact-row",
        busy = busy,
        errorMessage = errorMessage,
        dismissTag = "developer-contact-dismiss",
        onClick = onStartChat,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

@Composable
internal fun InboxProfileSetupRow(
    onOpenProfileSetup: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InboxPromptRow(
        title = stringResource(R.string.inbox_row_setup_profile_title),
        subtitle = stringResource(R.string.inbox_row_setup_profile_subtitle),
        icon = Icons.Outlined.AccountCircle,
        rowTag = "inbox-profile-setup-row",
        dismissTag = "inbox-profile-setup-dismiss",
        onClick = onOpenProfileSetup,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

@Composable
internal fun InboxNotificationRow(
    coordinator: NotificationPromptCoordinator,
    surface: NotificationPromptSurface,
    onPermissionChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberNotificationPromptRowState(coordinator, surface, onPermissionChanged)
    val rowTag =
        if (surface == NotificationPromptSurface.EMPTY_INBOX) "empty-inbox-notification-row"
        else "inbox-notification-row"
    val dismissTag =
        if (surface == NotificationPromptSurface.EMPTY_INBOX) "empty-inbox-notification-dismiss"
        else "inbox-notification-dismiss"
    InboxPromptRow(
        title = stringResource(R.string.notification_prompt_empty_title),
        subtitle =
            stringResource(
                if (rowState.useSettings) R.string.inbox_row_notifications_settings_subtitle
                else R.string.inbox_row_notifications_subtitle
            ),
        icon = Icons.Outlined.NotificationsActive,
        rowTag = rowTag,
        errorMessage =
            if (rowState.settingsUnavailable)
                stringResource(R.string.notification_open_android_settings_hint)
            else null,
        dismissTag = dismissTag,
        onClick = rowState.onEnable,
        onDismiss = rowState.onDismiss,
        modifier = modifier,
    )
}

@Composable
internal fun InboxEmptyPrompt(
    model: VipiModel,
    uiState: EmptyInboxUiState,
    actions: EmptyInboxActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().testTag("inbox-empty")) {
        InboxFindFriendRow(
            enabled = uiState.ready,
            title =
                if (uiState.canCompose) stringResource(R.string.inbox_row_find_friend_title)
                else uiState.newChatLabel,
            subtitle = stringResource(R.string.inbox_row_find_friend_subtitle),
            onClick = actions.onNewChat,
        )
        if (uiState.showDeveloperRow) {
            InboxDeveloperRow(
                busy = uiState.developerBusy,
                errorMessage = uiState.developerError,
                onStartChat = actions.onStartDeveloperChat,
                onDismiss = actions.onDismissDeveloperRow,
            )
        }
        val openProfile = actions.onOpenProfileSetup
        if (uiState.showProfileSetupRow && openProfile != null) {
            InboxProfileSetupRow(
                onOpenProfileSetup = openProfile,
                onDismiss = actions.onDismissProfileRow,
            )
        }
        if (uiState.showNotificationRow) {
            InboxNotificationRow(
                coordinator = model.notificationPrompts,
                surface = NotificationPromptSurface.EMPTY_INBOX,
                onPermissionChanged = model::notificationPermissionChanged,
            )
        }
    }
}
