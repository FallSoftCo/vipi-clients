package co.fallsoft.vipi.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.notifications.EmptyInboxNotificationCard
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiErrorContext
import co.fallsoft.vipi.transport.VipiErrorCopy
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiPressScale
import co.fallsoft.vipi.ui.vipiPrimaryBusyButtonColors
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val canInvite: Boolean,
    val inviteBusy: Boolean,
    val inviteError: Boolean,
    val developerBusy: Boolean,
    val developerError: String?,
    val ready: Boolean,
    val newChatLabel: String,
    val motionEnabled: Boolean,
    val minHeight: Dp,
)

internal data class EmptyInboxActions(
    val onInvite: () -> Unit,
    val onStartDeveloperChat: () -> Unit,
    val onCreateGroup: () -> Unit,
    val onNewChat: () -> Unit,
)

/**
 * Pure policy governing the default-featured `"Chat with @rjuniyer (developer)"` first-contact card
 * and clean clipboard/BiDi handle formatting (1:1 parity with iOS `DeveloperContactPolicy`).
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
                        ?: "Unblock @rjuniyer in Settings to start a chat."
                else ->
                    VipiErrorCopy.descriptor(failure, VipiErrorContext.DIRECT)?.let {
                        return it.resolve(context)
                    }
            }
        }
        return context?.getString(R.string.developer_contact_offline)
            ?: "You appear to be offline. Check your connection and try again to reach @rjuniyer."
    }
}

@Composable
internal fun DeveloperContactCard(
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    errorMessage: String? = null,
    onStartChat: () -> Unit,
) {
    val palette = vipiPalette()
    val dark = palette.canvas.luminance() < 0.5f
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.36f else 0.24f)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth().widthIn(max = 420.dp).testTag("developer-contact-card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(40.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                CircleShape,
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.developer_contact_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                    )
                    Text(
                        text = stringResource(R.string.developer_contact_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                    )
                }
            }
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = vipiDestructiveTextColor(),
                    textAlign = TextAlign.Start,
                    modifier =
                        Modifier.testTag("developer-contact-error").semantics {
                            liveRegion = LiveRegionMode.Polite
                        },
                )
            }
            Button(
                onClick = onStartChat,
                enabled = !busy,
                colors = vipiPrimaryBusyButtonColors(spinnerActive = busy),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("developer-contact-start"),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.developer_contact_start),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun EmptyInboxUsernameRow(username: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    var copied by remember(username) { mutableStateOf(false) }
    var copyToken by remember(username) { mutableStateOf<UUID?>(null) }
    val copiedAnnouncement = stringResource(R.string.empty_inbox_username_copied)
    val copyLabel = stringResource(R.string.empty_inbox_copy)
    val copiedLabel = stringResource(R.string.empty_inbox_copied)
    val display = remember(username) { DeveloperContactPolicy.displayHandle(username) }
    LaunchedEffect(copyToken) {
        if (copyToken == null) return@LaunchedEffect
        delay(2_500L)
        copied = false
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().widthIn(max = 420.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.empty_inbox_your_username),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
                SelectionContainer {
                    Text(
                        text = display,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.testTag("inbox-own-username"),
                    )
                }
            }
            Surface(
                onClick = {
                    val clean = DeveloperContactPolicy.copyableHandle(username) ?: return@Surface
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Vipi username", clean))
                    copied = true
                    copyToken = UUID.randomUUID()
                    VipiHaptics.selectionTick(view)
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                contentColor = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier.heightIn(min = 48.dp).testTag("inbox-copy-username").semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = if (copied) copiedAnnouncement else copyLabel
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector =
                            if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (copied) copiedLabel else copyLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LazyItemScope.InboxEmptyPrompt(
    model: VipiModel,
    uiState: EmptyInboxUiState,
    actions: EmptyInboxActions,
) {
    val activeChat = model.chat
    val profile = activeChat?.profile?.takeIf { uiState.canCompose }
    val showDeveloperCard =
        uiState.canCompose &&
            DeveloperContactPolicy.shouldShow(
                activeChat,
                hasPendingInvitation = hasActiveFriendInvitation(model),
            )
    val canCreateGroup = uiState.canCompose && activeChat?.groups != null
    val showNotificationCard =
        model.notificationPrompts.shouldShowEmptyInboxPrompt(
            signedInReady = uiState.canCompose,
            isEmpty = true,
        )
    Column(
        (if (showNotificationCard)
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp)
            else Modifier.fillParentMaxWidth().heightIn(min = uiState.minHeight).padding(24.dp))
            .testTag("inbox-empty"),
        verticalArrangement = if (showNotificationCard) Arrangement.Top else Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showNotificationCard) {
            EmptyInboxNotificationCard(
                coordinator = model.notificationPrompts,
                onPermissionChanged = model::notificationPermissionChanged,
                modifier = Modifier.widthIn(max = 380.dp),
            )
            Spacer(Modifier.height(20.dp))
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                Icons.Outlined.Forum,
                null,
                Modifier.padding(18.dp).size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.inbox_find_or_invite),
            textAlign = TextAlign.Center,
            fontSize = 23.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.inbox_empty_any_friend),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (profile != null) {
            Spacer(Modifier.height(16.dp))
            EmptyInboxUsernameRow(username = profile.username)
        }
        if (showDeveloperCard) {
            Spacer(Modifier.height(14.dp))
            DeveloperContactCard(
                busy = uiState.developerBusy,
                errorMessage = uiState.developerError,
                onStartChat = actions.onStartDeveloperChat,
            )
        }
        if (uiState.canInvite) {
            Spacer(Modifier.height(20.dp))
            val inviteInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = actions.onInvite,
                enabled = !uiState.inviteBusy,
                interactionSource = inviteInteraction,
                shape = RoundedCornerShape(18.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .heightIn(min = 52.dp)
                        .vipiPressScale(
                            inviteInteraction,
                            enabled = !uiState.inviteBusy,
                            motionEnabled = uiState.motionEnabled,
                        )
                        .testTag("inbox-invite-friend"),
            ) {
                Icon(Icons.Outlined.PersonAdd, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.nav_invite),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            AnimatedVisibility(
                visible = uiState.inviteError,
                enter = VipiMotion.bannerEnter(uiState.motionEnabled),
                exit = VipiMotion.bannerExit(uiState.motionEnabled),
            ) {
                Text(
                    stringResource(R.string.invitation_share_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        if (uiState.canCompose) {
            Spacer(Modifier.height(if (uiState.canInvite) 10.dp else 20.dp))
            OutlinedButton(
                onClick = actions.onNewChat,
                enabled = uiState.ready,
                shape = RoundedCornerShape(18.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .heightIn(min = 48.dp)
                        .testTag("inbox-find-username"),
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.inbox_find_by_username))
            }
            if (canCreateGroup) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = actions.onCreateGroup,
                    enabled = uiState.ready,
                    shape = RoundedCornerShape(18.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .widthIn(max = 320.dp)
                            .heightIn(min = 48.dp)
                            .testTag("inbox-create-group"),
                ) {
                    Icon(Icons.Outlined.GroupAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.empty_inbox_create_group))
                }
            }
        }
        if (!uiState.canCompose) {
            Spacer(Modifier.height(16.dp))
            val composeInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = actions.onNewChat,
                enabled = uiState.ready,
                interactionSource = composeInteraction,
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .vipiPressScale(
                            composeInteraction,
                            enabled = uiState.ready,
                            motionEnabled = uiState.motionEnabled,
                        )
                        .testTag("inbox-compose")
                        .semantics { contentDescription = uiState.newChatLabel },
            ) {
                Text(uiState.newChatLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { model.openGuide() },
            modifier = Modifier.testTag("inbox-empty-tour"),
        ) {
            Text(stringResource(R.string.mambo_reentry))
        }
    }
}
