package co.fallsoft.vipi.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.alonetime.AloneTimeVipCandidate
import co.fallsoft.vipi.alonetime.AloneTimeVipValidationResult
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette

/** Builds the list of trusted, non-blocked contacts eligible to reach you during Alone time. */
internal fun buildTrustedQuietTimeContacts(chat: ChatSession?): List<MeBotContact> {
    val session = chat ?: return emptyList()
    return session.acceptedPeers.mapNotNull { peerId ->
        if (peerId in session.blockedPeers) return@mapNotNull null
        val profile = session.contacts[peerId] ?: return@mapNotNull null
        MeBotContact(
            id = peerId.toString(),
            displayName = profile.displayName.ifBlank { profile.username },
            handle = profile.username,
            trusted = true,
        )
    }
}

/**
 * Toggles a trusted contact in Alone time reachability exceptions while enforcing `isTrusted` and
 * the `<= 2` cap through [AloneTimeLocalStore.configureVipPeers].
 */
internal fun toggleQuietTimeExceptionPeer(
    store: AloneTimeLocalStore,
    peerId: String,
    trustedPeerIds: Set<String>,
): AloneTimeVipValidationResult {
    val current = store.vipPeerIds
    val desired = if (peerId in current) current.filterNot { it == peerId } else current + peerId
    val candidates = desired.map { id ->
        AloneTimeVipCandidate(
            peerId = id,
            trust = EtiquetteTrustContext(isTrusted = id in trustedPeerIds),
        )
    }
    return store.configureVipPeers(candidates)
}

/**
 * Warm editorial Floor `-2` card letting people choose up to 2 friends who can still reach them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuietTimeExceptionsCard(
    store: AloneTimeLocalStore,
    trustedContacts: List<MeBotContact>,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val trusted = remember(trustedContacts) { trustedContacts.filter { it.trusted } }
    val trustedIds = remember(trusted) { trusted.mapTo(HashSet()) { it.id } }
    var capReached by remember { mutableStateOf(false) }

    UndergroundEditorialCard(title = "Who can reach you", colors = colors) {
        Column(
            modifier = modifier.fillMaxWidth().testTag("routine-quiet-exceptions-card"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Up to 2 people can still reach you during Alone time.",
                color = colors.secondaryInk,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
            if (trusted.isEmpty()) {
                Text(
                    text = "Add a close friend first to let them reach you during Alone time.",
                    color = colors.secondaryInk.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (contact in trusted) {
                        val isSelected = contact.id in store.vipPeerIds
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (isSelected) colors.actionFill else colors.botCardFill
                                    )
                                    .semantics {
                                        role = Role.Button
                                        selected = isSelected
                                    }
                                    .testTag("routine-quiet-exception-${contact.id}")
                                    .clickable {
                                        val res =
                                            toggleQuietTimeExceptionPeer(
                                                store = store,
                                                peerId = contact.id,
                                                trustedPeerIds = trustedIds,
                                            )
                                        if (res.rejected.isNotEmpty()) {
                                            capReached = true
                                            VipiHaptics.actionReject(view)
                                        } else {
                                            capReached = false
                                            VipiHaptics.selectionTick(view)
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = contact.displayName,
                                color = if (isSelected) colors.onAction else colors.ink,
                                fontSize = 14.sp,
                                fontWeight =
                                    if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            if (capReached) {
                Text(
                    text = "You can choose up to 2 people.",
                    color = colors.secondaryInk,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

/**
 * Tactile card wrapper hosting the 4-beat [CharacterEtiquetteWizard] for embedded callers such as
 * [PrivacySettingsSection].
 */
@Composable
internal fun EtiquetteSettingsSection(
    chat: ChatSession,
    vault: MessageVault,
    meStore: MeSpaceStore? = null,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.routine_wizard_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                )
                Text(
                    "Quick setup",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                )
            }
            CharacterEtiquetteWizard(chat = chat, vault = vault, meStore = meStore)
        }
    }
}

/**
 * Full-screen open-canvas flow launching the 4-beat [CharacterEtiquetteWizard] with large upper
 * hero visuals and thumb-zone anchored controls (zero drawer wrapper).
 */
@Composable
internal fun EtiquetteWizardModalSheet(
    chat: ChatSession,
    vault: MessageVault,
    meStore: MeSpaceStore?,
    aloneTimeStore: AloneTimeLocalStore? = null,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val cardColors =
        remember(meStore?.activeTheme) {
            (meStore?.activeTheme ?: MeSpaceAppTheme.GUAVA_CREAM).resolveColors(
                sanctuaryDesaturated = false
            )
        }
    val trustedContacts =
        remember(chat.contacts, chat.acceptedPeers, chat.blockedPeers) {
            buildTrustedQuietTimeContacts(chat)
        }
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Surface(
            color = palette.canvas,
            contentColor = palette.ink,
            modifier = Modifier.fillMaxSize().testTag("etiquette-wizard-fullscreen"),
        ) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .background(palette.canvas)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.routine_wizard_title),
                        fontFamily = FontFamily.Serif,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.ink,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cancel_action),
                            tint = palette.ink,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier =
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CharacterEtiquetteWizard(
                        chat = chat,
                        vault = vault,
                        meStore = meStore,
                        expandForFullScreen = true,
                        onSaved = onDismiss,
                    )
                    if (aloneTimeStore != null) {
                        QuietTimeExceptionsCard(
                            store = aloneTimeStore,
                            trustedContacts = trustedContacts,
                            colors = cardColors,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
