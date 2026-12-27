package co.fallsoft.vipi.chat

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneCallback
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.translationCodes
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.time.DateTimeException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VipiContactProfileSheet(
    profile: VipiLivingProfileData,
    actions: VipiProfileContactActions,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        VipiProfileShell(mode = VipiProfileShellMode.Contact(profile = profile, actions = actions))
    }
}

@Composable
internal fun ContactFooterSections(
    profile: VipiLivingProfileData,
    actions: VipiProfileContactActions,
) {
    val palette = vipiPalette()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!actions.isBlocked && !actions.isMessageRequest) {
            Row(
                modifier = Modifier.fillMaxWidth().testTag("contact-profile-quick-actions"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                actions.onCall?.let {
                    ContactQuickActionTile(
                        icon = Icons.Outlined.Call,
                        label = stringResource(R.string.profile_action_call),
                        onClick = it,
                        modifier = Modifier.weight(1f),
                    )
                }
                actions.onAskCallBack?.let {
                    ContactQuickActionTile(
                        icon = Icons.Outlined.PhoneCallback,
                        label = stringResource(R.string.profile_action_call_back),
                        onClick = it,
                        modifier = Modifier.weight(1f),
                    )
                }
                actions.onSearch?.let {
                    ContactQuickActionTile(
                        icon = Icons.Outlined.Search,
                        label = stringResource(R.string.profile_action_search),
                        onClick = it,
                        modifier = Modifier.weight(1f),
                    )
                }
                actions.onCustomSound?.let {
                    ContactQuickActionTile(
                        icon = Icons.Outlined.NotificationsActive,
                        label = stringResource(R.string.profile_action_sound),
                        onClick = it,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (!actions.isBlocked && !actions.isMessageRequest && actions.onOpenMediaDrawer != null) {
            DrawerSummaryCardRow(
                title = stringResource(R.string.drawer_title_direct),
                counts = actions.mediaCounts,
                isGroup = false,
                onClick = actions.onOpenMediaDrawer,
                modifier = Modifier.testTag("contact-profile-media-drawer"),
            )
        }

        if (!actions.isBlocked && !actions.isMessageRequest) {
            val relationship =
                classifyLearningRelationship(
                    actions.youKnown,
                    actions.youPractice,
                    actions.peerLearningContext,
                )
            val peerPractice = actions.peerLearningContext?.practice
            val canMatchPeer =
                relationship != LearningRelationship.TANDEM &&
                    peerPractice != null &&
                    peerPractice != actions.youPractice &&
                    peerPractice != actions.youKnown &&
                    peerPractice in translationCodes &&
                    actions.onMatchPeerLanguage != null
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().testTag("contact-profile-language-bridge"),
            ) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .let { mod ->
                                if (actions.onOpenLanguageBridge != null) {
                                    mod.clickable(onClick = actions.onOpenLanguageBridge)
                                } else mod
                            }
                            .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector =
                                if (relationship == LearningRelationship.TANDEM)
                                    Icons.Outlined.SwapHoriz
                                else Icons.Outlined.Translate,
                            contentDescription = null,
                            tint = palette.action,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.language_bridge_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    val peerKnown = actions.peerLearningContext?.known
                    val peerSummary =
                        when {
                            peerKnown != null && peerPractice != null ->
                                stringResource(
                                    R.string.language_bridge_peer_pair,
                                    peerKnown.uppercase(Locale.ROOT),
                                    peerPractice.uppercase(Locale.ROOT),
                                )
                            peerPractice != null ->
                                stringResource(
                                    R.string.language_bridge_peer_practicing,
                                    languageName(peerPractice),
                                )
                            else -> stringResource(R.string.language_bridge_peer_unshared)
                        }
                    val youLabel = stringResource(R.string.language_bridge_you_label)
                    Text(
                        text =
                            "$youLabel: ${actions.youKnown.uppercase(Locale.ROOT)} → ${actions.youPractice.uppercase(Locale.ROOT)}  ·  ${profile.displayName}: $peerSummary",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (canMatchPeer) {
                        val targetCode = peerPractice
                        FilledTonalButton(
                            onClick = { actions.onMatchPeerLanguage?.invoke(targetCode) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        ) {
                            Text(
                                stringResource(
                                    R.string.language_bridge_match_action,
                                    profile.displayName,
                                    languageName(targetCode),
                                )
                            )
                        }
                    }
                }
            }
        }

        ContactPrivacySafetySection(actions = actions)
    }
}

@Composable
private fun ContactPrivacySafetySection(actions: VipiProfileContactActions) {
    val palette = vipiPalette()
    Column(
        modifier = Modifier.fillMaxWidth().testTag("contact-profile-privacy-safety"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.profile_section_privacy_safety),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (!actions.isBlocked && !actions.isMessageRequest) {
                    val checked = actions.globalSharingEnabled && actions.chatSharingEnabled
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .toggleable(
                                    value = checked,
                                    enabled = actions.globalSharingEnabled,
                                    role = Role.Switch,
                                    onValueChange = actions.onToggleChatSharing,
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("contact-profile-share-language-toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Translate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.language_bridge_share_toggle),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = checked,
                            onCheckedChange = null,
                            enabled = actions.globalSharingEnabled,
                        )
                    }
                    HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
                }
                ContactSafetyRow(
                    icon = Icons.Outlined.Shield,
                    label = stringResource(R.string.security_verify_title),
                    onClick = actions.onVerifyEncryption,
                    testTag = "contact-profile-verify-encryption",
                )
                HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
                ContactSafetyRow(
                    icon = Icons.Outlined.Flag,
                    label = stringResource(R.string.group_member_report_action),
                    onClick = actions.onReport,
                    testTag = "contact-profile-report",
                )
                HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
                ContactSafetyRow(
                    icon = Icons.Outlined.Block,
                    label =
                        stringResource(
                            if (actions.isBlocked) R.string.chat_unblock_action
                            else R.string.chat_block_action
                        ),
                    destructive = !actions.isBlocked,
                    onClick = actions.onToggleBlock,
                    testTag = "contact-profile-block",
                )
                HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
                ContactSafetyRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = stringResource(R.string.delete_chat_action),
                    destructive = true,
                    onClick = actions.onDeleteChat,
                    testTag = "contact-profile-delete-chat",
                )
            }
        }
    }
}

@Composable
private fun ContactQuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val view = LocalView.current
    Surface(
        onClick = {
            VipiHaptics.selectionTick(view)
            onClick()
        },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ContactSafetyRow(
    icon: ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
    testTag: String,
) {
    val color =
        if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

internal data class DirectContactProfileParams(
    val chat: ChatSession,
    val peer: UUID,
    val conversation: ConversationRef.Direct,
    val messages: List<ChatItem>,
    val source: String,
    val target: String,
    val blocked: Boolean,
    val isMessageRequest: Boolean,
    val drawerAllowed: Boolean,
    val dialogs: FriendConversationDialogState,
    val requestDialogs: MessageRequestDialogState,
    val qol: DirectConversationQolState,
    val translation: ConversationTranslation?,
    val switcher: PracticeLanguageSwitcher,
    val onConversationLanguage: ((String) -> Unit)?,
    val onOpenLanguageBridge: () -> Unit,
    val onError: (String) -> Unit,
    val onDismiss: () -> Unit,
)

@Composable
internal fun DirectContactProfileHost(params: DirectContactProfileParams) {
    val chat = params.chat
    val peer = params.peer
    val conversation = params.conversation
    val blocked = params.blocked
    val isMessageRequest = params.isMessageRequest
    val dialogs = params.dialogs
    val requestDialogs = params.requestDialogs
    val context = LocalContext.current
    LaunchedEffect(peer) { chat.refreshPeerProfile(peer, force = true) }
    val contactRecord = chat.contacts[peer]
    val contactName = chat.name(peer)
    val peerLearningContext = remember(chat.revision, peer) { chat.peerLearningContext(peer) }
    val peerLocalTime =
        rememberPeerLocalTimeStatus(
            chat = chat,
            peer = peer,
            peerName = contactName,
            enabled = !blocked && !isMessageRequest,
        )
    val peerLocalMinute =
        remember(peerLocalTime?.peerZoneId) {
            val zone =
                peerLocalTime?.peerZoneId?.let { rawZoneId ->
                    try {
                        ZoneId.of(rawZoneId)
                    } catch (error: DateTimeException) {
                        Log.w(
                            "VipiContactProfile",
                            "Invalid peer timezone id: ${error.javaClass.simpleName}",
                        )
                        null
                    }
                } ?: ZoneId.systemDefault()
            val now = ZonedDateTime.now(zone)
            now.hour * 60 + now.minute
        }
    val globalSharing = remember(chat.revision) { chat.isGlobalLanguageSharingEnabled() }
    val chatSharing =
        remember(chat.revision, conversation) { chat.isChatLanguageSharingEnabled(conversation) }
    val mediaCounts =
        remember(chat.revision, peer) {
            chat.streakVault?.let { vault ->
                try {
                    ChatMediaDrawerStore.readCounts(vault, conversation)
                } catch (error: IllegalStateException) {
                    Log.w(
                        "VipiContactProfile",
                        "Failed reading media drawer counts: ${error.javaClass.simpleName}",
                    )
                    null
                } catch (error: IllegalArgumentException) {
                    Log.w(
                        "VipiContactProfile",
                        "Malformed media drawer counts: ${error.javaClass.simpleName}",
                    )
                    null
                }
            }
        }
    val livingData =
        VipiLivingProfileData(
            id = peer,
            displayName = contactName,
            username = contactRecord?.username,
            isGuest = contactRecord?.isGuest == true,
            localMinuteOfDay = peerLocalMinute,
            localTimeLabel = peerLocalTime?.formattedTime,
            languagesSummary = peerLearningContext?.practice?.let { languageName(it) },
        )
    val canInteract = !blocked && !isMessageRequest
    val onDismiss = params.onDismiss
    VipiContactProfileSheet(
        profile = livingData,
        actions =
            VipiProfileContactActions(
                isBlocked = blocked,
                isMessageRequest = isMessageRequest,
                youKnown = params.source,
                youPractice = params.target,
                youMode = params.translation?.mode ?: ImmersionMode.NEW_WORD,
                peerLearningContext = peerLearningContext,
                peerLocalTime = peerLocalTime,
                globalSharingEnabled = globalSharing,
                chatSharingEnabled = chatSharing,
                mediaCounts = mediaCounts,
                onCall =
                    if (canInteract) {
                        {
                            onDismiss()
                            if (chat.isGuest) chat.onGuestClaimRequested?.invoke()
                            else {
                                val controller = VoiceCallController.ensureInitialized(context)
                                val gate = controller.startOutgoingCall(chat, peer)
                                explainCallGateFailure(context, gate)?.let(params.onError)
                            }
                        }
                    } else null,
                onAskCallBack =
                    if (canInteract) {
                        {
                            onDismiss()
                            dialogs.showCallMeSheet = true
                        }
                    } else null,
                onSearch =
                    if (canInteract) {
                        {
                            onDismiss()
                            params.qol.showSearchSheet = true
                        }
                    } else null,
                onCustomSound =
                    if (canInteract) {
                        {
                            onDismiss()
                            dialogs.showCustomSoundSheet = true
                        }
                    } else null,
                onOpenMediaDrawer =
                    if (canInteract && params.drawerAllowed) {
                        {
                            onDismiss()
                            dialogs.showMediaDrawer = true
                        }
                    } else null,
                onOpenLanguageBridge =
                    if (canInteract && params.drawerAllowed) {
                        {
                            onDismiss()
                            params.onOpenLanguageBridge()
                        }
                    } else null,
                onMatchPeerLanguage = { selected ->
                    val apply =
                        params.onConversationLanguage
                            ?: {
                                chat.setConversationLanguage(conversation, it)
                            }
                    params.switcher.switchLanguage(selected, params.messages.map { it.text }) {
                        apply(selected)
                    }
                    onDismiss()
                },
                onToggleChatSharing = { chat.setChatLanguageSharingEnabled(conversation, it) },
                onVerifyEncryption = {
                    onDismiss()
                    dialogs.showSecurityNumber = true
                },
                onReport = {
                    onDismiss()
                    dialogs.chooseReport = true
                },
                onToggleBlock = {
                    onDismiss()
                    if (isMessageRequest) requestDialogs.confirmBlockRequest = true
                    else dialogs.confirmBlock = true
                },
                onDeleteChat = {
                    onDismiss()
                    if (isMessageRequest) requestDialogs.confirmDeleteRequest = true
                    else requestDialogs.confirmDeleteChat = true
                },
            ),
        onDismiss = onDismiss,
    )
}
