package co.fallsoft.vipi.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.HumanReportStore
import co.fallsoft.vipi.chat.autoLinks
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun UndergroundBlockedPeopleCard(chat: ChatSession, colors: MeThemeResolvedColors) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmUnblock by remember(chat) { mutableStateOf<UUID?>(null) }
    var busyPeer by remember(chat) { mutableStateOf<UUID?>(null) }
    var notice by remember(chat) { mutableStateOf<String?>(null) }
    val sortedPeers =
        HumanReportStore.sortBlockedPeers(chat.blockedPeers) { chat.blockedPeerName(it) }
    UndergroundEditorialCard(stringResource(R.string.settings_blocked_people), colors) {
        sortedPeers.forEach { peer ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        chat.blockedPeerName(peer),
                        color = colors.ink,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    chat.blockedPeerUsername(peer)?.let {
                        Text(
                            "@$it",
                            color = colors.secondaryInk,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (busyPeer == peer) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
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
        notice?.let {
            Text(
                it,
                color = vipiDestructiveTextColor(),
                style = MaterialTheme.typography.bodySmall,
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
                        confirmUnblock = null
                        busyPeer = peer
                        scope.launch {
                            try {
                                chat.setBlocked(false, peer)
                            } catch (c: CancellationException) {
                                throw c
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
internal fun UndergroundAutoLinksCard(
    vault: co.fallsoft.vipi.crypto.MessageVault,
    colors: MeThemeResolvedColors,
) {
    val scope = rememberCoroutineScope()
    val mutex = remember(vault) { Mutex() }
    var auto by remember(vault) { mutableStateOf(false) }
    var error by remember(vault) { mutableStateOf(false) }
    LaunchedEffect(vault) {
        auto =
            withContext(Dispatchers.IO) {
                suspendRunCatching { vault.autoLinks() }.getOrDefault(false)
            }
    }
    UndergroundEditorialCard(stringResource(R.string.settings_link_previews_section), colors) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings-auto-links"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.message_auto_links),
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = auto,
                onCheckedChange = { value ->
                    val prev = auto
                    auto = value
                    error = false
                    scope.launch {
                        val saved = mutex.withLock {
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
                            auto = prev
                            error = true
                        }
                    }
                },
            )
        }
        if (error) {
            Text(
                stringResource(R.string.settings_save_failed),
                color = vipiDestructiveTextColor(),
            )
        }
        Text(
            stringResource(R.string.message_link_consent),
            color = colors.secondaryInk,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun UndergroundAboutCard(model: VipiModel, colors: MeThemeResolvedColors) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    var linkError by remember { mutableStateOf<String?>(null) }
    UndergroundEditorialCard(stringResource(R.string.settings_about), colors) {
        SettingsPrivacyPromise()
        listOf(R.string.nav_privacy to "privacy", R.string.nav_terms to "terms").forEach {
            (title, path) ->
            SettingsAction(stringResource(title)) {
                runCatching { uri.openUri("https://mambovipi.app/$path.html") }
                    .onFailure { linkError = context.getString(R.string.settings_page_open_failed) }
            }
        }
        linkError?.let { Text(it, color = vipiDestructiveTextColor()) }
        SettingsAction(stringResource(R.string.licenses_title)) { model.navigate(Screen.LICENSES) }
        Text(
            stringResource(R.string.settings_maker_credit),
            color = colors.secondaryInk,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun UndergroundAccountVaultCard(
    model: VipiModel,
    chat: ChatSession?,
    profile: co.fallsoft.vipi.chat.ChatProfile?,
    colors: MeThemeResolvedColors,
    onSaveAccount: () -> Unit,
    onLinkFallsoft: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
) {
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val deletionLoadFailed = model.deletion.loadFailed
    val showSave = shouldShowSettingsSaveAccount(isGuest)
    val showSignOut =
        shouldShowSettingsSignOut(
            model.authentication.userID,
            profile != null,
            chat != null,
            deletionLoadFailed,
        )
    val showDelete =
        shouldShowSettingsDeleteAccount(
            model.authentication.userID,
            profile != null,
            chat != null,
            isGuest,
            deletionLoadFailed,
        )
    if (!showSave && !showSignOut && !showDelete) return
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth().testTag("settings-account-vault"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Outlined.Shield,
                    null,
                    tint = Color(0xFF5D9482),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    stringResource(R.string.settings_account),
                    color = colors.secondaryInk,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (showSave) {
                SettingsAction(
                    stringResource(R.string.guest_save_account),
                    Modifier.testTag("settings-guest-save-account"),
                    enabled = !model.signingOut && !model.authentication.busy,
                    action = onSaveAccount,
                )
            }
            if (
                profile != null && chat != null && !isGuest && model.authentication.canLinkFallsoft
            ) {
                SettingsAction(
                    stringResource(R.string.fallsoft_link_title),
                    Modifier.testTag("fallsoft-link-start"),
                    enabled = !model.authentication.busy && chat.eventDevice() != null,
                    action = onLinkFallsoft,
                )
            }
            if (showSignOut) {
                SettingsAction(
                    stringResource(R.string.auth_sign_out_action),
                    Modifier.testTag("settings-sign-out"),
                    enabled = !model.signingOut && !model.authentication.busy,
                    action = onSignOut,
                )
            }
            if (showDelete) {
                HorizontalDivider(
                    color = colors.separator.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                SettingsAction(
                    stringResource(R.string.deletion_action),
                    Modifier.testTag("settings-delete-account"),
                    destructive = true,
                    action = onDeleteAccount,
                )
            }
        }
    }
}
