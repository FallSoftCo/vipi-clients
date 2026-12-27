package co.fallsoft.vipi.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChangeUsernameDialog
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ContactAvatar
import co.fallsoft.vipi.chat.EditDisplayNameDialog
import co.fallsoft.vipi.chat.HumanReportStore
import co.fallsoft.vipi.chat.ProfileAvatarEditor
import co.fallsoft.vipi.chat.autoLinks
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.notifications.NotificationSetup
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.ScreenSpot
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
private fun SettingsIdentityHeader(
    profile: co.fallsoft.vipi.chat.ChatProfile,
    onEditName: () -> Unit,
) {
    val context = LocalContext.current
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onEditName)
            .semantics {
                contentDescription = context.getString(R.string.edit_display_name_title)
            }
            .testTag("settings-edit-display-name-header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ContactAvatar(profile.displayName, profile.id, diameter = 52.dp)
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    profile.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = secondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                "@" + profile.username,
                style = MaterialTheme.typography.bodyMedium,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ScreenSpot(R.drawable.vipi_spot_settings)
    }
}

@Composable
private fun SettingsProfileHeaderSection(
    model: VipiModel,
    chat: ChatSession,
    profile: co.fallsoft.vipi.chat.ChatProfile,
) {
    var editingDisplayName by rememberSaveable { mutableStateOf(false) }
    var editingUsername by rememberSaveable { mutableStateOf(false) }
    Column {
        SettingsIdentityHeader(profile) { editingDisplayName = true }
        ProfileAvatarEditor(chat, profile.id)
        SettingsAction(
            stringResource(R.string.settings_change_username),
            Modifier.testTag("settings-change-username"),
            value = "@" + profile.username,
        ) {
            editingUsername = true
        }
        InviteFriendButton(model, settings = true)
    }
    if (editingDisplayName) EditDisplayNameDialog(chat) { editingDisplayName = false }
    if (editingUsername) ChangeUsernameDialog(chat) { editingUsername = false }
}

@Composable
internal fun SettingsView(model: VipiModel) {
    val context = LocalContext.current
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var linkError by remember { mutableStateOf<String?>(null) }
    val chat = model.chat
    val profile = chat?.profile
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val appearanceTitle =
        when (model.appearance) {
            Appearance.SYSTEM -> R.string.appearance_system
            Appearance.LIGHT -> R.string.appearance_light
            Appearance.DARK -> R.string.appearance_dark
        }
    var appearancePicker by rememberSaveable { mutableStateOf(false) }
    if (profile != null && !isGuest) {
        SettingsProfileHeaderSection(model, chat, profile)
    }
    SettingsGroup(stringResource(R.string.settings_section_chats)) {
        LanguageSettingsLink(languageName(model.targetLanguage)) {
            model.navigate(Screen.LANGUAGE_DOWNLOAD)
        }
        SettingsAction(
            stringResource(R.string.mambo_reentry),
            Modifier.testTag("settings-mambo-guide"),
        ) {
            model.openGuide()
        }
        SettingsAction(stringResource(R.string.nav_help), Modifier.testTag("settings-help")) {
            model.navigate(Screen.HELP)
        }
        if (profile != null && !isGuest)
            SettingsAction(stringResource(R.string.backup_title)) {
                model.navigate(Screen.BACKUP)
            }
        ImmersionMembershipSettingsRow(model = model, isGuest = isGuest)
    }
    SettingsGroup(stringResource(R.string.settings_appearance)) {
        SettingsAction(
            stringResource(R.string.settings_theme),
            value = stringResource(appearanceTitle),
        ) {
            appearancePicker = true
        }
        SettingsSwitch(
            stringResource(R.string.animate_conversation_background),
            model.animateConversationBackground,
            "settings-conversation-motion",
            model::changeConversationAnimation,
        )
    }
    if (appearancePicker)
        AlertDialog(
            onDismissRequest = { appearancePicker = false },
            title = { Text(stringResource(R.string.settings_theme)) },
            text = {
                Column {
                    Appearance.entries.forEach { choice ->
                        val label =
                            when (choice) {
                                Appearance.SYSTEM -> R.string.appearance_system
                                Appearance.LIGHT -> R.string.appearance_light
                                Appearance.DARK -> R.string.appearance_dark
                            }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(role = Role.RadioButton) {
                                    model.changeAppearance(choice)
                                    appearancePicker = false
                                }
                                .semantics { selected = model.appearance == choice }
                                .heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(model.appearance == choice, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(label))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { appearancePicker = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    if (chat?.ready == true)
        SettingsGroup(stringResource(R.string.settings_notifications)) {
            NotificationSetup(model.notificationPrompts, ::NotificationSettingsActionRow)
            var previewError by remember(chat) { mutableStateOf(false) }
            SettingsSwitch(
                stringResource(R.string.settings_message_previews),
                chat.notificationPreviews,
                "settings-message-previews",
            ) { enabled ->
                previewError = runCatching { chat.changeNotificationPreviews(enabled) }.isFailure
            }
            if (previewError)
                Text(
                    stringResource(R.string.settings_save_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(14.dp)
            ) {
                Text(
                    stringResource(R.string.settings_example),
                    style = MaterialTheme.typography.labelMedium,
                    color = secondary,
                )
                Text(
                    if (chat.notificationPreviews) stringResource(R.string.settings_sample_sender)
                    else stringResource(R.string.app_brand_name),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(
                        if (chat.notificationPreviews) R.string.settings_sample_message
                        else R.string.notification_new_message_body
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                stringResource(R.string.settings_preview_lockscreen),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
    if (chat != null && chat.blockedPeers.isNotEmpty()) {
        BlockedPeopleSection(chat)
    }
    chat?.streakVault?.let { vault -> PrivacySettingsSection(chat, vault) }
    chat?.streakVault?.let { vault ->
        SettingsGroup(stringResource(R.string.settings_link_previews_section)) {
            val autoLinksScope = rememberCoroutineScope()
            val writeMutex = remember(vault) { Mutex() }
            var auto by remember(vault) { mutableStateOf(false) }
            var autoLinksError by remember(vault) { mutableStateOf(false) }
            LaunchedEffect(vault) {
                auto =
                    withContext(Dispatchers.IO) {
                        suspendRunCatching { vault.autoLinks() }.getOrDefault(false)
                    }
            }
            SettingsSwitch(
                stringResource(R.string.message_auto_links),
                auto,
                "settings-auto-links",
            ) { value ->
                val previous = auto
                auto = value
                autoLinksError = false
                autoLinksScope.launch {
                    val saved = writeMutex.withLock {
                        withContext(Dispatchers.IO) {
                            suspendRunCatching {
                                vault.transaction {
                                    vault.put(
                                        "local",
                                        "auto-link-preview",
                                        byteArrayOf(if (value) 1 else 0),
                                    )
                                }
                            }
                                .isSuccess
                        }
                    }
                    if (!saved) {
                        auto = previous
                        autoLinksError = true
                    }
                }
            }
            if (autoLinksError)
                Text(
                    stringResource(R.string.settings_save_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            Text(
                stringResource(R.string.message_link_consent),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    SettingsGroup(stringResource(R.string.settings_about)) {
        listOf(R.string.nav_privacy to "privacy", R.string.nav_terms to "terms").forEach {
            (title, path) ->
            if (title == R.string.nav_privacy) SettingsPrivacyPromise()
            SettingsAction(stringResource(title)) {
                runCatching { uri.openUri("https://mambovipi.app/$path.html") }
                    .onFailure { linkError = context.getString(R.string.settings_page_open_failed) }
            }
        }
        linkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        SettingsAction(stringResource(R.string.licenses_title)) { model.navigate(Screen.LICENSES) }
        Text(
            stringResource(R.string.settings_maker_credit),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
        )
    }
    SettingsAccountSection(model = model, chat = chat, profile = profile)
}

internal fun shouldShowSettingsSignOut(
    userID: String?,
    hasProfile: Boolean,
    hasChat: Boolean,
    deletionLoadFailed: Boolean = false,
): Boolean = userID != null || hasProfile || hasChat || deletionLoadFailed

internal fun shouldShowSettingsSaveAccount(isGuest: Boolean): Boolean = isGuest

internal fun shouldShowSettingsDeleteAccount(
    userID: String?,
    hasProfile: Boolean,
    hasChat: Boolean,
    isGuest: Boolean = false,
    deletionLoadFailed: Boolean = false,
): Boolean = hasProfile || (isGuest && (userID != null || hasChat || deletionLoadFailed))

@Composable
private fun SettingsAccountSection(
    model: VipiModel,
    chat: ChatSession?,
    profile: co.fallsoft.vipi.chat.ChatProfile?,
) {
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val deletionLoadFailed = model.deletion.loadFailed
    val showSaveAccount = shouldShowSettingsSaveAccount(isGuest = isGuest)
    val showSignOut =
        shouldShowSettingsSignOut(
            userID = model.authentication.userID,
            hasProfile = profile != null,
            hasChat = chat != null,
            deletionLoadFailed = deletionLoadFailed,
        )
    val showDeleteAccount =
        shouldShowSettingsDeleteAccount(
            userID = model.authentication.userID,
            hasProfile = profile != null,
            hasChat = chat != null,
            isGuest = isGuest,
            deletionLoadFailed = deletionLoadFailed,
        )
    if (!showSaveAccount && !showSignOut && !showDeleteAccount) return
    val context = LocalContext.current
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsGroup(stringResource(R.string.settings_account)) {
        if (showSaveAccount) {
            SettingsAction(
                stringResource(R.string.guest_save_account),
                Modifier.testTag("settings-guest-save-account"),
                enabled = !model.signingOut && !model.authentication.busy,
            ) {
                model.showGuestClaimSheet = true
            }
            Text(
                stringResource(R.string.guest_settings_section_note),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
        if (profile != null && chat != null && !isGuest && model.authentication.canLinkFallsoft) {
            SettingsAction(
                stringResource(R.string.fallsoft_link_title),
                Modifier.testTag("fallsoft-link-start"),
                enabled = !model.authentication.busy && chat.eventDevice() != null,
            ) {
                model.beginFallsoftLink(context)
            }
            Text(
                stringResource(R.string.fallsoft_link_detail),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
            model.authentication.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (showSignOut) {
            SettingsAction(
                stringResource(R.string.auth_sign_out_action),
                Modifier.testTag("settings-sign-out"),
                enabled = !model.signingOut && !model.authentication.busy,
            ) {
                model.signOutFromOnboarding()
            }
        }
        if (showDeleteAccount) {
            SettingsAction(
                stringResource(R.string.deletion_action),
                Modifier.testTag("settings-delete-account"),
                destructive = true,
            ) {
                model.navigate(Screen.DELETE_ACCOUNT)
            }
        }
    }
}

@Composable
private fun BlockedPeopleSection(chat: ChatSession) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    var confirmUnblock by remember(chat) { mutableStateOf<UUID?>(null) }
    var busyPeer by remember(chat) { mutableStateOf<UUID?>(null) }
    var notice by remember(chat) { mutableStateOf<String?>(null) }
    val sortedPeers =
        HumanReportStore.sortBlockedPeers(chat.blockedPeers) { peer -> chat.blockedPeerName(peer) }

    SettingsGroup(stringResource(R.string.settings_blocked_people)) {
        sortedPeers.forEach { peer ->
            val name = chat.blockedPeerName(peer)
            val username = chat.blockedPeerUsername(peer)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    username?.let {
                        Text("@$it", style = MaterialTheme.typography.bodySmall, color = secondary)
                    }
                }
                if (busyPeer == peer) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(
                        onClick = {
                            notice = null
                            confirmUnblock = peer
                        },
                        enabled = busyPeer == null && chat.ready,
                        modifier =
                            Modifier.testTag("settings-unblock-${peer.toString().lowercase()}"),
                    ) {
                        Text(stringResource(R.string.chat_unblock_action))
                    }
                }
            }
        }
        notice?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    confirmUnblock?.let { peer ->
        AlertDialog(
            onDismissRequest = { confirmUnblock = null },
            title = {
                Text(stringResource(R.string.unblock_person_question, chat.blockedPeerName(peer)))
            },
            text = { Text(stringResource(R.string.chat_unblock_detail)) },
            dismissButton = {
                TextButton(onClick = { confirmUnblock = null }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (busyPeer != null) return@TextButton
                        confirmUnblock = null
                        busyPeer = peer
                        notice = null
                        scope.launch {
                            try {
                                chat.setBlocked(false, peer)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                notice = context.getString(R.string.chat_change_unconfirmed)
                            } finally {
                                busyPeer = null
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.chat_unblock_action))
                }
            },
        )
    }
}

@Composable
private fun SettingsGroup(title: String, rows: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
        )
        HorizontalDivider()
        rows()
    }
}

@Composable
internal fun SettingsAction(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    action: () -> Unit,
) {
    val color = if (destructive) vipiDestructiveTextColor() else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (value != null && androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text(
                title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = color.copy(alpha = if (enabled) 1f else .55f),
            )
            value?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSwitch(
    title: String,
    checked: Boolean,
    tag: String,
    change: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .testTag(tag)
            .toggleable(checked, role = Role.Switch, onValueChange = change)
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
internal fun LanguageSettingsLink(language: String, onClick: () -> Unit) =
    SettingsAction(
        stringResource(R.string.languages_downloads_title),
        value = language,
        action = onClick,
    )

@Composable
internal fun InviteFriendButton(model: VipiModel, settings: Boolean = false) {
    if (model.chat?.profile == null) return
    val context = LocalContext.current
    val title = stringResource(R.string.nav_invite)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    fun share() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val text = model.personalInvitationText(context)
                val intent =
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(intent, title))
                error = false
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
            }
        }
    }
    if (settings) SettingsAction(title, enabled = !busy, action = ::share)
    else TextButton(onClick = ::share, enabled = !busy) { Text(title) }
    if (error)
        Text(
            stringResource(R.string.invitation_share_failed),
            style = MaterialTheme.typography.bodySmall,
        )
}

@Composable
private fun ImmersionMembershipSettingsRow(model: VipiModel, isGuest: Boolean) {
    val quota = model.chat?.immersionQuota ?: return
    if (isGuest) return
    val valueText =
        if (quota.hasUnlimitedImmersion) stringResource(R.string.quota_settings_active)
        else quota.prefetchedOffer?.formattedPrice
    SettingsAction(
        title = stringResource(R.string.quota_settings_unlimited_title),
        modifier = Modifier.testTag("settings-unlimited-immersion"),
        value = valueText,
    ) {
        quota.openCheckoutSheetManually()
    }
}

@Composable
private fun NotificationSettingsActionRow(title: String, value: String, onClick: () -> Unit) {
    SettingsAction(title, value = value, action = onClick)
}
