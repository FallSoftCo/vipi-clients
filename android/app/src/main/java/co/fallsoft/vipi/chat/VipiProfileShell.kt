package co.fallsoft.vipi.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.NightlightRound
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneCallback
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ContactAvatar
import co.fallsoft.vipi.chat.DrawerCountsState
import co.fallsoft.vipi.chat.DrawerSummaryCardRow
import co.fallsoft.vipi.chat.LearningContextPayload
import co.fallsoft.vipi.chat.LearningRelationship
import co.fallsoft.vipi.chat.PeerLocalTimeStatus
import co.fallsoft.vipi.chat.classifyLearningRelationship
import co.fallsoft.vipi.horizon.HorizonBiomeArtwork
import co.fallsoft.vipi.horizon.HorizonWorldBiome
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.translationCodes
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import java.util.UUID

/**
 * Shared living-profile data model rendered identically for BOTH `VipiProfileShellMode.Self`
 * (Floor `-1` `"Me"`) and `VipiProfileShellMode.Contact` (1:1 conversation header sheet).
 * Any future `"Me"` feature added here automatically appears on contacts whenever shared.
 */
data class VipiLivingProfileData(
    val id: UUID,
    val displayName: String,
    val username: String?,
    val isGuest: Boolean = false,
    val biome: HorizonWorldBiome = HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD,
    val isNight: Boolean = false,
    val placeLabel: String? = null,
    val rhythmLabel: String? = null,
    val localTimeLabel: String? = null,
    val languagesSummary: String? = null,
)

/** Footer actions unique to Floor `-1` `"Me"` (`.self`). */
data class VipiProfileSelfActions(
    val onEditDisplayName: () -> Unit = {},
    val onOpenYourLook: () -> Unit = {},
    val onOpenRhythmWizard: () -> Unit = {},
    val onOpenAloneTime: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
)

/** Footer actions unique to 1:1 Contact profile (`.contact`). */
internal data class VipiProfileContactActions(
    val isBlocked: Boolean = false,
    val isMessageRequest: Boolean = false,
    val youKnown: String = "en",
    val youPractice: String = "es",
    val youMode: ImmersionMode = ImmersionMode.NEW_WORD,
    val peerLearningContext: LearningContextPayload? = null,
    val peerLocalTime: PeerLocalTimeStatus? = null,
    val globalSharingEnabled: Boolean = true,
    val chatSharingEnabled: Boolean = true,
    val mediaCounts: DrawerCountsState? = null,
    val onCall: (() -> Unit)? = null,
    val onAskCallBack: (() -> Unit)? = null,
    val onSearch: (() -> Unit)? = null,
    val onCustomSound: (() -> Unit)? = null,
    val onOpenMediaDrawer: (() -> Unit)? = null,
    val onOpenLanguageBridge: (() -> Unit)? = null,
    val onMatchPeerLanguage: ((String) -> Unit)? = null,
    val onToggleChatSharing: (Boolean) -> Unit = {},
    val onVerifyEncryption: () -> Unit = {},
    val onReport: () -> Unit = {},
    val onToggleBlock: () -> Unit = {},
    val onDeleteChat: () -> Unit = {},
)

/** Mode discriminator for the single unified `VipiProfileShell`. */
internal sealed interface VipiProfileShellMode {
    data class Self(
        val profile: VipiLivingProfileData,
        val actions: VipiProfileSelfActions,
    ) : VipiProfileShellMode

    data class Contact(
        val profile: VipiLivingProfileData,
        val actions: VipiProfileContactActions,
    ) : VipiProfileShellMode
}

/**
 * Shared Core hero + identity + Living Profile modules reused verbatim by BOTH Floor `-1` `"Me"`
 * and 1:1 Contact profile sheets.
 */
@Composable
fun VipiProfileShellHeaderCore(
    profile: VipiLivingProfileData,
    editableDisplayName: Boolean,
    onEditDisplayName: (() -> Unit)? = null,
    avatarHeroContent: (@Composable () -> Unit)? = null,
    trailingBackdropControls: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Column(modifier = modifier.fillMaxWidth()) {
        ProfileShellBackdropHero(
            biome = profile.biome,
            isNight = profile.isNight,
            trailingBackdropControls = trailingBackdropControls,
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Box(
                modifier =
                    Modifier.offset(y = (-34).dp)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                        .border(2.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        .border(1.dp, palette.separator.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (avatarHeroContent != null) avatarHeroContent()
                else ContactAvatar(profile.displayName, profile.id, diameter = 70.dp)
            }
            ProfileShellIdentityBlock(
                profile = profile,
                editableDisplayName = editableDisplayName,
                onEditDisplayName = onEditDisplayName,
            )
        }
    }
}

@Composable
private fun ProfileShellBackdropHero(
    biome: HorizonWorldBiome,
    isNight: Boolean,
    trailingBackdropControls: (@Composable () -> Unit)?,
) {
    val isDark = MaterialTheme.colorScheme.background.luminanceLikeDark()
    Box(modifier = Modifier.fillMaxWidth().height(116.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            with(HorizonBiomeArtwork) {
                drawBiomeBackdrop(
                    biome = biome,
                    groundY = size.height * 0.80f,
                    isNight = isNight,
                )
            }
        }
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.65f to Color.Black.copy(alpha = if (isDark) 0.25f else 0.08f),
                            1f to MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        )
                    )
        )
        if (trailingBackdropControls != null) {
            Box(
                modifier =
                    Modifier.align(Alignment.TopEnd).padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                trailingBackdropControls()
            }
        }
    }
}

@Composable
private fun ProfileShellIdentityBlock(
    profile: VipiLivingProfileData,
    editableDisplayName: Boolean,
    onEditDisplayName: (() -> Unit)?,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val palette = vipiPalette()
    val editA11y = stringResource(R.string.edit_display_name_title)
    val copiedMsg = stringResource(R.string.profile_handle_copied)
    Column(
        modifier = Modifier.offset(y = (-24).dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val nameRowModifier =
            if (editableDisplayName && onEditDisplayName != null) {
                Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        VipiHaptics.selectionTick(view)
                        onEditDisplayName()
                    }
                    .semantics { contentDescription = editA11y }
                    .padding(vertical = 2.dp)
                    .testTag("profile-shell-display-name-edit")
            } else {
                Modifier.testTag("profile-shell-display-name")
            }
        Row(
            modifier = nameRowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = profile.displayName,
                fontSize = 26.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (editableDisplayName && onEditDisplayName != null) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        ProfileShellMetaRow(profile = profile, context = context, copiedMsg = copiedMsg)
        ProfileShellLivingModulesRow(profile = profile, palette = palette)
    }
}

@Composable
private fun ProfileShellMetaRow(
    profile: VipiLivingProfileData,
    context: Context,
    copiedMsg: String,
) {
    val view = LocalView.current
    val palette = vipiPalette()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        profile.username?.takeIf { it.isNotBlank() }?.let { rawHandle ->
            val handleText = "@${rawHandle.removePrefix("@")}"
            Row(
                modifier =
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val cm =
                                context.getSystemService(Context.CLIPBOARD_SERVICE)
                                    as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("username", handleText))
                            VipiHaptics.selectionTick(view)
                            Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                        }
                        .padding(vertical = 2.dp)
                        .testTag("profile-shell-handle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = handleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = stringResource(R.string.profile_copy_handle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        if (profile.isGuest) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.testTag("profile-shell-guest-badge"),
            ) {
                Text(
                    text = stringResource(R.string.profile_guest_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        profile.localTimeLabel?.takeIf { it.isNotBlank() }?.let { timeText ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.testTag("profile-shell-local-time"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileShellLivingModulesRow(
    profile: VipiLivingProfileData,
    palette: co.fallsoft.vipi.ui.VipiPalette,
) {
    val modules = buildList {
        profile.placeLabel?.takeIf { it.isNotBlank() }?.let { add(Icons.Outlined.Place to it) }
        profile.rhythmLabel?.takeIf { it.isNotBlank() }?.let { add(Icons.Outlined.Schedule to it) }
        profile.languagesSummary?.takeIf { it.isNotBlank() }?.let {
            add(Icons.Outlined.Translate to it)
        }
    }
    if (modules.isEmpty()) return
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth().testTag("profile-shell-living-modules"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        modules.forEach { (icon, label) ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Unified `VipiProfileShell` composable used for BOTH Floor `-1` `"Me"` (`.Self`) and 1:1 Contact
 * profiles (`.Contact`).
 */
@Composable
internal fun VipiProfileShell(
    mode: VipiProfileShellMode,
    avatarHeroContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    when (mode) {
        is VipiProfileShellMode.Self ->
            Column(modifier = modifier.fillMaxWidth().testTag("vipi-profile-shell-self")) {
                VipiProfileShellHeaderCore(
                    profile = mode.profile,
                    editableDisplayName = true,
                    onEditDisplayName = mode.actions.onEditDisplayName,
                    avatarHeroContent = avatarHeroContent,
                )
                SelfFooterQuickLinks(mode.actions)
            }
        is VipiProfileShellMode.Contact ->
            Column(
                modifier =
                    modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(bottom = 24.dp)
                        .testTag("vipi-profile-shell-contact"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                VipiProfileShellHeaderCore(
                    profile = mode.profile,
                    editableDisplayName = false,
                    avatarHeroContent = avatarHeroContent,
                )
                ContactFooterSections(profile = mode.profile, actions = mode.actions)
            }
    }
}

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
        VipiProfileShell(
            mode = VipiProfileShellMode.Contact(profile = profile, actions = actions),
        )
    }
}

@Composable
private fun SelfFooterQuickLinks(actions: VipiProfileSelfActions) {
    val palette = vipiPalette()
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp)
                .offset(y = (-12).dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SelfActionChip(
            icon = Icons.Outlined.Palette,
            label = stringResource(R.string.profile_self_your_look),
            onClick = actions.onOpenYourLook,
            borderColor = palette.separator.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
        SelfActionChip(
            icon = Icons.Outlined.NightlightRound,
            label = stringResource(R.string.me_space_step_alone_time),
            onClick = actions.onOpenAloneTime,
            borderColor = palette.separator.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
        SelfActionChip(
            icon = Icons.Outlined.Settings,
            label = stringResource(R.string.nav_settings),
            onClick = actions.onOpenSettings,
            borderColor = palette.separator.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SelfActionChip(
    icon: ImageVector,
    label: String,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Surface(
        onClick = {
            VipiHaptics.selectionTick(view)
            onClick()
        },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 44.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ContactFooterSections(
    profile: VipiLivingProfileData,
    actions: VipiProfileContactActions,
) {
    val palette = vipiPalette()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Quick actions row (hidden cleanly when blocked or message request)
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

        // Shared Media & Links summary card opening ChatMediaDrawer
        if (!actions.isBlocked && !actions.isMessageRequest && actions.onOpenMediaDrawer != null) {
            DrawerSummaryCardRow(
                title = stringResource(R.string.drawer_title_direct),
                counts = actions.mediaCounts,
                isGroup = false,
                onClick = actions.onOpenMediaDrawer,
                modifier = Modifier.testTag("contact-profile-media-drawer"),
            )
        }

        // Language Bridge section (inline pair + Match button + tap to open full sheet)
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
                    Text(
                        text =
                            "${actions.youKnown.uppercase(Locale.ROOT)} → ${actions.youPractice.uppercase(Locale.ROOT)}  ·  " +
                                (peerPractice?.let { languageName(it) }
                                    ?: stringResource(R.string.language_bridge_peer_unshared)),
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

        // Privacy & Safety cleanly nested at the bottom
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
            Icon(icon, contentDescription = null, tint = palette.action, modifier = Modifier.size(20.dp))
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

private fun Color.luminanceLikeDark(): Boolean = (red * 0.299f + green * 0.587f + blue * 0.114f) < 0.5f

internal fun ChatProfile.toLivingProfileData(
    biome: HorizonWorldBiome = HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD,
    isNight: Boolean = false,
    placeLabel: String? = null,
    rhythmLabel: String? = null,
    localTimeLabel: String? = null,
    languagesSummary: String? = null,
): VipiLivingProfileData =
    VipiLivingProfileData(
        id = id,
        displayName = displayName,
        username = username,
        isGuest = isGuest,
        biome = biome,
        isNight = isNight,
        placeLabel = placeLabel,
        rhythmLabel = rhythmLabel,
        localTimeLabel = localTimeLabel,
        languagesSummary = languagesSummary,
    )

internal data class DirectContactProfileParams(
    val chat: ChatSession,
    val peer: UUID,
    val conversation: co.fallsoft.vipi.immersion.ConversationRef.Direct,
    val messages: List<ChatItem>,
    val source: String,
    val target: String,
    val blocked: Boolean,
    val isMessageRequest: Boolean,
    val drawerAllowed: Boolean,
    val dialogs: FriendConversationDialogState,
    val requestDialogs: MessageRequestDialogState,
    val qol: DirectConversationQolState,
    val translation: co.fallsoft.vipi.immersion.ConversationTranslation?,
    val switcher: co.fallsoft.vipi.immersion.PracticeLanguageSwitcher,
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
    androidx.compose.runtime.LaunchedEffect(peer) { chat.refreshPeerProfile(peer, force = true) }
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
    val globalSharing = remember(chat.revision) { chat.isGlobalLanguageSharingEnabled() }
    val chatSharing =
        remember(chat.revision, conversation) { chat.isChatLanguageSharingEnabled(conversation) }
    val mediaCounts =
        remember(chat.revision, peer) {
            chat.streakVault?.let {
                runCatching { ChatMediaDrawerStore.readCounts(it, conversation) }.getOrNull()
            }
        }
    val livingData =
        VipiLivingProfileData(
            id = peer,
            displayName = contactName,
            username = contactRecord?.username,
            isGuest = contactRecord?.isGuest == true,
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
                            ?: { chat.setConversationLanguage(conversation, it) }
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
