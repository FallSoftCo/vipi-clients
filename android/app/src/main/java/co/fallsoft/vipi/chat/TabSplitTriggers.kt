package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.PhotoTextOverlayController
import co.fallsoft.vipi.media.PhotoViewportState
import co.fallsoft.vipi.ui.VipiPalettes
import java.util.UUID

internal data class ReceiptSplitPillColors(
    val container: Color,
    val border: Color,
    val icon: Color,
    val text: Color,
)

internal fun receiptSplitPillColors(): ReceiptSplitPillColors {
    // Dark translucent scrim pill rendered over full-screen photo viewer: always use the reviewed
    // Dark palette accent token so icon/border retain >= 3:1 contrast in Light, Dark, and HC modes.
    val accent = VipiPalettes.Dark.action
    return ReceiptSplitPillColors(
        container = Color(0xE6141418),
        border = accent.copy(alpha = 0.80f),
        icon = accent,
        text = Color.White,
    )
}

/**
 * Attachment `+` menu button shared by 1:1 and Group composers exposing Plans & Tab Split actions.
 */
@Composable
internal fun TabSplitAttachMenuButton(
    enabled: Boolean,
    onSplitTab: () -> Unit,
    onPlanTrip: (() -> Unit)? = null,
    onSharedChecklist: (() -> Unit)? = null,
    onFindATime: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.testTag("chat-attach-plus-button"),
        ) {
            Icon(
                Icons.Outlined.AddCircleOutline,
                contentDescription = stringResource(R.string.tab_split_attach_menu_desc),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (onPlanTrip != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plans_menu_trip)) },
                    leadingIcon = { Icon(Icons.Outlined.Luggage, contentDescription = null) },
                    modifier = Modifier.testTag("attach-menu-plan-trip"),
                    onClick = {
                        expanded = false
                        onPlanTrip()
                    },
                )
            }
            if (onSharedChecklist != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plans_menu_checklist)) },
                    leadingIcon = { Icon(Icons.Outlined.Checklist, contentDescription = null) },
                    modifier = Modifier.testTag("attach-menu-shared-list"),
                    onClick = {
                        expanded = false
                        onSharedChecklist()
                    },
                )
            }
            if (onFindATime != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plans_menu_availability)) },
                    leadingIcon = {
                        Icon(Icons.Outlined.EventAvailable, contentDescription = null)
                    },
                    modifier = Modifier.testTag("attach-menu-find-time"),
                    onClick = {
                        expanded = false
                        onFindATime()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tab_split_menu_action)) },
                leadingIcon = {
                    Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null)
                },
                modifier = Modifier.testTag("attach-menu-split-tab"),
                onClick = {
                    expanded = false
                    onSplitTab()
                },
            )
        }
    }
}

/**
 * Quiet `"Split receipt?"` pill rendered passively inside `FullScreenPhotoViewer` from
 * already-computed/cached Wave 5B-2 OCR results (never auto-runs ML Kit OCR on photo open).
 */
@Composable
internal fun ReceiptSplitViewerPill(
    @Suppress("UNUSED_PARAMETER") bitmap: Bitmap,
    viewport: PhotoViewportState,
    textController: PhotoTextOverlayController,
    onSplitReceipt: (ParsedReceipt) -> Unit,
    preferredCurrency: String? = null,
    conversationLanguage: String? = null,
) {
    var dismissed by remember(textController.attachmentId) { mutableStateOf(false) }
    val fallbackCurrency =
        remember(preferredCurrency, conversationLanguage) {
            ReceiptLayoutParser.inferFallbackCurrency(preferredCurrency, conversationLanguage)
        }
    val receipt =
        remember(textController.attachmentId, textController.recognizedRawLines, fallbackCurrency) {
            val existing = textController.recognizedRawLines
            if (existing.isEmpty()) null
            else ReceiptLayoutParser.parse(existing, fallbackCurrency).takeIf { it.isLikelyReceipt }
        }
    if (receipt == null || dismissed || !viewport.chromeVisible || viewport.gestureActive) return

    val pillColors = receiptSplitPillColors()
    Box(Modifier.fillMaxSize()) {
        Surface(
            shape = CircleShape,
            color = pillColors.container,
            border = BorderStroke(1.dp, pillColors.border),
            shadowElevation = 8.dp,
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = if (viewport.hasCaption) 92.dp else 28.dp)
                    .clickable {
                        dismissed = true
                        onSplitReceipt(receipt)
                    }
                    .testTag("photo-viewer-split-receipt-pill"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = pillColors.icon,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.tab_split_receipt_pill),
                    color = pillColors.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Coordinates creating `tab_split` `collab_obj` cards and auto-dispatching 1:1 E2EE DM requests.
 */
internal object TabSplitDispatcher {
    suspend fun dispatchDirectSplit(
        chat: ChatSession,
        peer: UUID,
        title: String,
        currency: String,
        sharesMinor: Map<String, Long>,
        creditorRails: List<PaymentRail>,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val selfId = requireNotNull(chat.profile?.id)
        val splitId = UUID.randomUUID().toString()
        val totalMinor = sharesMinor.values.sum()
        val collab =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = title,
                currency = currency,
                totalMinor = totalMinor,
                creditorId = selfId.toString(),
                sharesMinor = sharesMinor,
                groupId = null,
                nowMs = nowMs,
            )
        val debtorShare = sharesMinor[peer.toString()] ?: 0L
        val dmRequest =
            if (debtorShare > 0L) {
                PaymentRequestPayload(
                    splitId = splitId,
                    groupId = null,
                    title = title,
                    amountMinor = debtorShare,
                    currency = currency,
                    memo = title,
                    creditorId = selfId.toString(),
                    creditorRails = creditorRails,
                )
            } else null
        val fallback =
            dmRequest?.plainTextFallback()
                ?: "Split: $title · ${PaymentDeepLinkBuilder.formatDisplayAmount(totalMinor, currency)}"
        chat.sendWithFeaturesAsync(
            text = fallback,
            peer = peer,
            features = ChatFeatures(collabObj = collab, paymentRequest = dmRequest),
            silent = false,
        )
        chat.requestSynchronize()
        return splitId
    }

    suspend fun dispatchGroupSplit(
        chat: ChatSession,
        groupsSession: GroupsSession,
        group: GroupSnapshot,
        title: String,
        currency: String,
        sharesMinor: Map<String, Long>,
        creditorRails: List<PaymentRail>,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val selfId = requireNotNull(chat.profile?.id)
        val splitId = UUID.randomUUID().toString()
        val totalMinor = sharesMinor.values.sum()
        val collab =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = title,
                currency = currency,
                totalMinor = totalMinor,
                creditorId = selfId.toString(),
                sharesMinor = sharesMinor,
                groupId = group.id.toString(),
                nowMs = nowMs,
            )
        val groupFallback =
            "Split: $title · ${PaymentDeepLinkBuilder.formatDisplayAmount(totalMinor, currency)}"
        val queued =
            groupsSession.enqueueOutgoing(
                group = group,
                text = groupFallback,
                features = ChatFeatures(collabObj = collab),
            )
        if (queued == null) return splitId

        // Auto-dispatch 1:1 E2EE Payment Request DM cards to each non-creditor debtor.
        for ((participantStr, shareMinor) in sharesMinor) {
            if (shareMinor <= 0L || participantStr == selfId.toString()) continue
            val debtorId =
                suspendRunCatching { UUID.fromString(participantStr) }.getOrNull() ?: continue
            if (debtorId in chat.blockedPeers || debtorId in chat.peersNeedingRecovery) continue
            val hasUnverifiedIdentity =
                chat.sessionVault?.let { vault ->
                    chat.vaultWork.run {
                        PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, debtorId)
                    }
                } == true
            if (hasUnverifiedIdentity) continue
            val req =
                PaymentRequestPayload(
                    splitId = splitId,
                    groupId = group.id.toString(),
                    title = title,
                    amountMinor = shareMinor,
                    currency = currency,
                    memo = "$title (${group.title})",
                    creditorId = selfId.toString(),
                    creditorRails = creditorRails,
                )
            suspendRunCatching {
                chat.sendWithFeaturesAsync(
                    text = req.plainTextFallback(),
                    peer = debtorId,
                    features = ChatFeatures(collabObj = collab, paymentRequest = req),
                    silent = false,
                )
            }
        }
        chat.requestSynchronize()
        return splitId
    }
}
