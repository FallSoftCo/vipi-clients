package co.fallsoft.vipi.app

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChangeUsernameDialog
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.EditDisplayNameDialog
import co.fallsoft.vipi.chat.HumanReportStore
import co.fallsoft.vipi.chat.autoLinks
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsView(model: VipiModel) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    val scope = rememberCoroutineScope()
    val chat = model.chat
    val profile = chat?.profile
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val meStore = model.spatialShell.meStore
    val rhythm = meStore.horizonRhythm
    val themeColors = remember(meStore.activeTheme) { meStore.activeTheme.resolveColors(false) }

    var editingDisplayName by rememberSaveable { mutableStateOf(false) }
    var editingUsername by rememberSaveable { mutableStateOf(false) }
    var appearancePicker by rememberSaveable { mutableStateOf(false) }
    var showEtiquetteWizard by rememberSaveable { mutableStateOf(false) }
    var showPlaceStudio by rememberSaveable { mutableStateOf(false) }
    var showSoundPicker by rememberSaveable { mutableStateOf(false) }
    var showNotificationsSheet by rememberSaveable { mutableStateOf(false) }
    var notificationsAllowed by remember(context) { mutableStateOf(PushDelivery.allowed(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = PushDelivery.allowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val vaultAvailable = chat?.streakVault != null
    LaunchedEffect(vaultAvailable) {
        if (!vaultAvailable) {
            showEtiquetteWizard = false
            showSoundPicker = false
        }
    }
    var inviteBusy by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf(false) }
    var packCount by remember { mutableStateOf<Int?>(null) }
    var soundPolicy by remember { mutableStateOf(CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY) }

    LaunchedEffect(context) {
        packCount = withContext(Dispatchers.IO) { resolveInstalledPackCount(context) }
    }
    LaunchedEffect(chat?.streakVault, chat?.revision) {
        val vault = chat?.streakVault ?: return@LaunchedEffect
        soundPolicy =
            withContext(Dispatchers.IO) {
                suspendRunCatching { CustomSoundStore.readGlobalPolicy(vault) }
                    .getOrDefault(CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY)
            }
    }

    val buildingName =
        remember(rhythm.homeBuildingId, rhythm.primaryPlaceId) {
            val id = MeRoutinePlacementResolver.effectiveHomeBuilding(rhythm).first
            MeRoutinePlacementResolver.availableHomeBuildings().firstOrNull { it.id == id }?.name
                ?: "Home"
        }

    fun shareInvite() {
        if (inviteBusy || profile == null) return
        inviteBusy = true
        scope.launch {
            try {
                val text = model.personalInvitationText(context)
                val intent =
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(
                    Intent.createChooser(intent, context.getString(R.string.nav_invite))
                )
                inviteError = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                inviteError = true
            } finally {
                inviteBusy = false
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (profile != null && !isGuest) {
            SettingsIdentityStudioCard(
                chat,
                profile,
                { editingDisplayName = true },
                { editingUsername = true },
            )
        }
        SettingsStudioDashboard(
            model = model,
            state =
                SettingsDashboardUiState(
                    wakeText =
                        CelestialRhythmMath.formatMinute(rhythm.wakeMinuteOfDay, locale, is24Hour),
                    sleepText =
                        CelestialRhythmMath.formatMinute(rhythm.sleepStartMinute, locale, is24Hour),
                    quietActive =
                        chat?.cachedLocalRoutineConfig?.schedule?.blocks?.any {
                            it.kind == RoutineWindowKind.DOWNTIME
                        } == true,
                    placeName = meStore.effectiveHorizonPlaceDisplayName(),
                    buildingName = buildingName,
                    themeColors = themeColors,
                    soundPolicy = soundPolicy,
                    packCount = packCount,
                    notificationsAllowed = notificationsAllowed,
                    showBackup = profile != null && !isGuest,
                    vaultAvailable = vaultAvailable,
                ),
            actions =
                SettingsDashboardActions(
                    onOpenEtiquette = {
                        if (chat?.streakVault != null) showEtiquetteWizard = true
                    },
                    onOpenPlace = { showPlaceStudio = true },
                    onOpenSounds = {
                        if (chat?.streakVault != null) showSoundPicker = true
                    },
                    onOpenNotifications = { showNotificationsSheet = true },
                ),
        )
        if (profile != null) {
            InviteFriendStudioCard(busy = inviteBusy, error = inviteError, onShare = ::shareInvite)
        }
        SettingsStudioCard(stringResource(R.string.settings_section_chats)) {
            SettingsAction(
                stringResource(R.string.mambo_reentry),
                Modifier.testTag("settings-mambo-guide"),
            ) {
                model.openGuide()
            }
            SettingsAction(stringResource(R.string.nav_help), Modifier.testTag("settings-help")) {
                model.navigate(Screen.HELP)
            }
            ImmersionMembershipSettingsRow(model = model, isGuest = isGuest)
        }
        val appearanceTitle =
            when (model.appearance) {
                Appearance.SYSTEM -> R.string.appearance_system
                Appearance.LIGHT -> R.string.appearance_light
                Appearance.DARK -> R.string.appearance_dark
            }
        SettingsStudioCard(stringResource(R.string.settings_appearance)) {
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
        if (chat?.ready == true) {
            SettingsStudioCard(stringResource(R.string.settings_notifications)) {
                SettingsNotificationsPreviewCard(model, chat) { title, checked, tag, onChange ->
                    SettingsSwitch(title, checked, tag, onChange)
                }
            }
        }
        if (chat != null && chat.blockedPeers.isNotEmpty()) BlockedPeopleSection(chat)
        chat?.streakVault?.let { vault ->
            PrivacySettingsSection(
                chat = chat,
                vault = vault,
                includeEtiquette = false,
                includeCustomSounds = false,
            )
            SettingsAutoLinksCard(vault)
        }
        SettingsAboutCard(model)
        Spacer(Modifier.height(4.dp))
        SettingsAccountSection(model = model, chat = chat, profile = profile)
    }

    if (editingDisplayName && chat != null)
        EditDisplayNameDialog(chat) { editingDisplayName = false }
    if (editingUsername && chat != null) ChangeUsernameDialog(chat) { editingUsername = false }
    if (appearancePicker)
        AppearancePickerDialog(
            model.appearance,
            {
                model.changeAppearance(it)
                appearancePicker = false
            },
        ) {
            appearancePicker = false
        }
    SettingsViewModals(
        model = model,
        chat = chat,
        showEtiquetteWizard = showEtiquetteWizard,
        showPlaceStudio = showPlaceStudio,
        showSoundPicker = showSoundPicker,
        showNotificationsSheet = showNotificationsSheet,
        onEtiquetteChange = { showEtiquetteWizard = it },
        onPlaceChange = { showPlaceStudio = it },
        onSoundChange = { showSoundPicker = it },
        onNotificationsDismiss = {
            showNotificationsSheet = false
            notificationsAllowed = PushDelivery.allowed(context)
        },
    )
}

@Composable
private fun SettingsViewModals(
    model: VipiModel,
    chat: ChatSession?,
    showEtiquetteWizard: Boolean,
    showPlaceStudio: Boolean,
    showSoundPicker: Boolean,
    showNotificationsSheet: Boolean,
    onEtiquetteChange: (Boolean) -> Unit,
    onPlaceChange: (Boolean) -> Unit,
    onSoundChange: (Boolean) -> Unit,
    onNotificationsDismiss: () -> Unit,
) {
    SettingsStudioModals(
        model = model,
        chat = chat,
        modalState =
            SettingsStudioModalState(
                showEtiquetteWizard = showEtiquetteWizard,
                showPlaceStudio = showPlaceStudio,
                showSoundPicker = showSoundPicker,
                showNotificationsSheet = showNotificationsSheet,
            ),
        callbacks =
            SettingsStudioModalCallbacks(
                onDismissEtiquette = { onEtiquetteChange(false) },
                onDismissPlace = { onPlaceChange(false) },
                onOpenEtiquetteFromPlace = {
                    onPlaceChange(false)
                    if (chat?.streakVault != null) onEtiquetteChange(true)
                },
                onDismissSounds = { onSoundChange(false) },
                onDismissNotifications = onNotificationsDismiss,
            ),
    )
}

@Composable
private fun SettingsAboutCard(model: VipiModel) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var linkError by remember { mutableStateOf<String?>(null) }
    SettingsStudioCard(stringResource(R.string.settings_about)) {
        listOf(R.string.nav_privacy to "privacy", R.string.nav_terms to "terms").forEach {
            (title, path) ->
            if (title == R.string.nav_privacy) SettingsPrivacyPromise()
            SettingsAction(stringResource(title)) {
                runCatching { uri.openUri("https://mambovipi.app/$path.html") }
                    .onFailure { linkError = context.getString(R.string.settings_page_open_failed) }
            }
        }
        linkError?.let { Text(it, color = palette.failed) }
        SettingsAction(stringResource(R.string.licenses_title)) { model.navigate(Screen.LICENSES) }
        Text(
            stringResource(R.string.settings_maker_credit),
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondary,
        )
    }
}

@Composable
private fun SettingsAutoLinksCard(vault: co.fallsoft.vipi.crypto.MessageVault) {
    val palette = vipiPalette()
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
    SettingsStudioCard(stringResource(R.string.settings_link_previews_section)) {
        SettingsSwitch(stringResource(R.string.message_auto_links), auto, "settings-auto-links") {
            value ->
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
                color = palette.failed,
            )
        Text(
            stringResource(R.string.message_link_consent),
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondary,
        )
    }
}

@Composable
private fun AppearancePickerDialog(
    current: Appearance,
    onSelect: (Appearance) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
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
                            .clickable(role = Role.RadioButton) { onSelect(choice) }
                            .semantics { selected = current == choice }
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(current == choice, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(label))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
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
            model.authentication.userID,
            profile != null,
            chat != null,
            deletionLoadFailed,
        )
    val showDeleteAccount =
        shouldShowSettingsDeleteAccount(
            model.authentication.userID,
            profile != null,
            chat != null,
            isGuest,
            deletionLoadFailed,
        )
    if (!showSaveAccount && !showSignOut && !showDeleteAccount) return
    val context = LocalContext.current
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier = Modifier.fillMaxWidth().testTag("settings-account-vault"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                stringResource(R.string.settings_account),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.secondary,
                modifier = Modifier.semantics { heading() },
            )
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
                    color = palette.secondary,
                )
            }
            if (
                profile != null && chat != null && !isGuest && model.authentication.canLinkFallsoft
            ) {
                SettingsAction(
                    stringResource(R.string.fallsoft_link_title),
                    Modifier.testTag("fallsoft-link-start"),
                    enabled = !model.authentication.busy && chat.eventDevice() != null,
                ) {
                    model.beginFallsoftLink(context)
                }
                co.fallsoft.vipi.ui.VipiBrandText(
                    stringResource(R.string.fallsoft_link_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                )
                model.authentication.error?.let { Text(it, color = palette.failed) }
            }
            if (showSignOut)
                SettingsAction(
                    stringResource(R.string.auth_sign_out_action),
                    Modifier.testTag("settings-sign-out"),
                    enabled = !model.signingOut && !model.authentication.busy,
                ) {
                    model.signOutFromOnboarding()
                }
            if (showDeleteAccount) {
                HorizontalDivider(
                    color = palette.separator.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 4.dp),
                )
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
}

@Composable
private fun BlockedPeopleSection(chat: ChatSession) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = vipiPalette()
    var confirmUnblock by remember(chat) { mutableStateOf<UUID?>(null) }
    var busyPeer by remember(chat) { mutableStateOf<UUID?>(null) }
    var notice by remember(chat) { mutableStateOf<String?>(null) }
    val sortedPeers =
        HumanReportStore.sortBlockedPeers(chat.blockedPeers) { chat.blockedPeerName(it) }
    SettingsStudioCard(stringResource(R.string.settings_blocked_people)) {
        sortedPeers.forEach { peer ->
            val username = chat.blockedPeerUsername(peer)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        chat.blockedPeerName(peer),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.ink,
                    )
                    username?.let {
                        Text(
                            "@$it",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondary,
                        )
                    }
                }
                if (busyPeer == peer)
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else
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
        notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.failed) }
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
private fun SettingsStudioCard(title: String, rows: @Composable ColumnScope.() -> Unit) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            co.fallsoft.vipi.ui.VipiBrandText(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = palette.secondary,
                modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
            )
            rows()
        }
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
                co.fallsoft.vipi.ui.VipiBrandText(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = color,
                    useBrandTint = !destructive,
                )
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            co.fallsoft.vipi.ui.VipiBrandText(
                title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = color.copy(alpha = if (enabled) 1f else .55f),
                useBrandTint = !destructive && enabled,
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
internal fun LanguageSettingsLink(language: String? = null, onClick: () -> Unit) =
    SettingsAction(
        stringResource(R.string.languages_downloads_title),
        modifier = Modifier.testTag("language-settings-link"),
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
            } catch (cancelled: CancellationException) {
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
        stringResource(R.string.quota_settings_unlimited_title),
        modifier = Modifier.testTag("settings-unlimited-immersion"),
        value = valueText,
    ) {
        quota.openCheckoutSheetManually()
    }
}
