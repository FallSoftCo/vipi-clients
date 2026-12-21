package co.fallsoft.vipi.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Calm aggregate Group / Chat summary card for `collab_obj` (`kind = "tab_split"`), rendering live
 * merged settlement progress (`"1 of 3 settled"`) from `VipiCollabStore`.
 */
@Composable
internal fun TabSplitSummaryCard(
    chat: ChatSession,
    ref: ConversationRef,
    wireObj: CollabWireObject,
    author: (UUID) -> String,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
) {
    if (wireObj.kind != CollabKind.TAB_SPLIT) return
    val vault = chat.streakVault
    val selfId = chat.profile?.id
    var merged by remember(vault, ref, wireObj.id) { mutableStateOf(wireObj) }
    LaunchedEffect(vault, chat.revision, groupsSession?.revision, wireObj.id, ref) {
        merged =
            if (vault == null) wireObj
            else
                withContext(Dispatchers.IO) {
                    VipiCollabStore.get(vault, ref, wireObj.id) ?: wireObj
                }
    }
    val currency = TabSplitCollabCodec.currency(merged)
    val totalMinor = TabSplitCollabCodec.totalMinor(merged)
    val (settled, totalDebtors) = TabSplitCollabCodec.settlementProgress(merged)
    val creditorIdStr = TabSplitCollabCodec.creditorId(merged)
    val isCreditor = selfId != null && creditorIdStr == selfId.toString()
    var expanded by remember(merged.id, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val shares = TabSplitCollabCodec.sharesMinor(merged)
    val hasClaimedPaid =
        shares.keys.any { pidStr ->
            pidStr != creditorIdStr &&
                TabSplitCollabCodec.settlementState(merged, pidStr) ==
                    TabSettlementState.CLAIMED_PAID
        }

    if (wireObj.op == CollabOp.PATCH) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text =
                    stringResource(
                        R.string.tab_split_progress_settled,
                        PaymentDeepLinkBuilder.formatDisplayAmount(totalMinor, currency),
                        settled,
                        totalDebtors,
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clickable { expanded = !expanded }
                .testTag("tab-split-summary-card-${merged.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        merged.title.ifBlank { stringResource(R.string.plans_badge_tab_split) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(
                            R.string.tab_split_progress_settled,
                            PaymentDeepLinkBuilder.formatDisplayAmount(totalMinor, currency),
                            settled,
                            totalDebtors,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (totalDebtors > 0 && settled >= totalDebtors) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = stringResource(R.string.tab_split_all_settled_desc),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                } else if (!expanded && hasClaimedPaid) {
                    TabSplitClaimedPaidBadge(
                        modifier = Modifier.testTag("tab-split-claimed-paid-header-badge")
                    )
                }
            }
            if (expanded) {
                shares.forEach { (pidStr, amt) ->
                    if (pidStr == creditorIdStr) return@forEach
                    val pid = runCatching { UUID.fromString(pidStr) }.getOrNull()
                    val name = pid?.let(author) ?: stringResource(R.string.group_role_member)
                    val state = TabSplitCollabCodec.settlementState(merged, pidStr)
                    TabSplitDebtorRow(
                        pidStr = pidStr,
                        debtorLabel =
                            "$name · ${PaymentDeepLinkBuilder.formatDisplayAmount(amt, currency)}",
                        state = state,
                        canConfirmPaid =
                            isCreditor && state != TabSettlementState.CONFIRMED && pid != null,
                        onConfirmPaid = {
                            if (pid != null) {
                                sendConfirmPaidUpdate(
                                    chat = chat,
                                    existing = merged,
                                    debtorId = pid,
                                    groupsSession = groupsSession,
                                    group = group,
                                    scope = scope,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabSplitClaimedPaidBadge(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.tab_split_status_claimed_paid),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun TabSplitDebtorRow(
    pidStr: String,
    debtorLabel: String,
    state: TabSettlementState,
    canConfirmPaid: Boolean,
    onConfirmPaid: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            debtorLabel,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        if (state == TabSettlementState.CLAIMED_PAID) {
            TabSplitClaimedPaidBadge(
                modifier = Modifier.testTag("tab-split-claimed-paid-badge-$pidStr")
            )
        }
        if (canConfirmPaid) {
            TextButton(onClick = onConfirmPaid) {
                Text(stringResource(R.string.tab_split_confirm_paid), fontSize = 12.sp)
            }
        } else if (state != TabSettlementState.CLAIMED_PAID) {
            val badge =
                when (state) {
                    TabSettlementState.CONFIRMED -> stringResource(R.string.tab_split_status_paid)
                    TabSettlementState.OPEN -> stringResource(R.string.tab_split_status_open)
                    TabSettlementState.CLAIMED_PAID ->
                        stringResource(R.string.tab_split_status_claimed_paid)
                }
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * 1:1 E2EE Payment Request DM card with smart rail intersection, strict anti-phishing local
 * deep-link synthesis, Identity-Change Safety Lock, and bidirectional `"Mark sent"` / `"Confirm
 * paid"` settlement actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaymentRequestDmCard(
    chat: ChatSession,
    peer: UUID,
    request: PaymentRequestPayload,
    outgoing: Boolean,
    onOpenSecurityNumber: () -> Unit,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val vault = chat.streakVault
    val selfId = chat.profile?.id ?: return
    if (
        !PeerPaymentProfileStore.isAuthorizedPaymentRequest(
            request = request,
            outgoing = outgoing,
            peer = peer,
            accountId = selfId,
        )
    ) {
        return
    }
    val isCreditor = outgoing
    val isDebtor = !outgoing
    val cardState = rememberPaymentRequestCardState(chat, vault, peer, selfId, request, outgoing)
    val identityLocked = cardState.identityLocked
    val liveCollab = cardState.liveCollab
    val settlementState = cardState.settlementState
    val claimedRail = cardState.claimedRail
    val groupUuid = cardState.groupUuid
    val rankedRails = cardState.rankedRails
    var selectedRailIdx by remember(request.splitId, rankedRails.size) { mutableStateOf(0) }
    val activeRail = rankedRails.getOrNull(selectedRailIdx)
    val activeSpec =
        remember(activeRail, request.amountMinor, request.currency, request.memo) {
            activeRail?.let {
                PaymentDeepLinkBuilder.build(
                    rail = it,
                    amountMinor = request.amountMinor,
                    currency = request.currency,
                    memo = request.memo,
                )
            }
        }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("payment-request-dm-card-${request.splitId}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        request.title.ifBlank {
                            stringResource(R.string.tab_split_payment_request_title)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        PaymentDeepLinkBuilder.formatDisplayAmount(
                            request.amountMinor,
                            request.currency,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (settlementState == TabSettlementState.CONFIRMED) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        stringResource(R.string.tab_split_settled_confirmed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (isDebtor) {
                if (identityLocked) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().testTag("payment-identity-lock-banner"),
                    ) {
                        Column(
                            Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    stringResource(R.string.payment_identity_lock_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                            Text(
                                stringResource(R.string.payment_identity_lock_detail),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            OutlinedButton(onClick = onOpenSecurityNumber) {
                                Text(stringResource(R.string.payment_identity_verify_action))
                            }
                        }
                    }
                } else {
                    if (rankedRails.size > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rankedRails.forEachIndexed { idx, rail ->
                                FilterChip(
                                    selected = idx == selectedRailIdx,
                                    onClick = { selectedRailIdx = idx },
                                    label = { Text(rail.kind.displayName) },
                                )
                            }
                        }
                    }
                    if (activeSpec != null) {
                        if (activeSpec.isCopyOnly) {
                            Text(
                                activeSpec.instructionText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = {
                                    copyToClipboard(context, activeSpec.copyText)
                                    Toast.makeText(
                                            context,
                                            R.string.tab_split_copied_toast,
                                            Toast.LENGTH_SHORT,
                                        )
                                        .show()
                                },
                                modifier = Modifier.fillMaxWidth().testTag("payment-copy-button"),
                            ) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Text(" ${stringResource(R.string.tab_split_copy_instructions)}")
                            }
                        } else {
                            val amtText =
                                PaymentDeepLinkBuilder.formatDisplayAmount(
                                    request.amountMinor,
                                    request.currency,
                                )
                            PaymentPayRailButton(
                                amtText = amtText,
                                railName = activeSpec.rail.kind.displayName,
                                onClick = { launchPaymentDeepLink(context, activeSpec) },
                            )
                        }
                    }
                    if (settlementState == TabSettlementState.CLAIMED_PAID) {
                        Text(
                            stringResource(R.string.tab_split_marked_sent_waiting),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        OutlinedButton(
                            onClick = {
                                val baseObj =
                                    liveCollab
                                        ?: TabSplitCollabCodec.createSplitObject(
                                            splitId = request.splitId,
                                            title = request.title,
                                            currency = request.currency,
                                            totalMinor = request.amountMinor,
                                            creditorId = request.creditorId,
                                            sharesMinor =
                                                mapOf(selfId.toString() to request.amountMinor),
                                            groupId = request.groupId,
                                            nowMs = System.currentTimeMillis(),
                                        )
                                val patch =
                                    TabSplitCollabCodec.buildMarkSentPatch(
                                        existing = baseObj,
                                        debtorId = selfId.toString(),
                                        railKindWire = activeRail?.kind?.wire,
                                        nowMs = System.currentTimeMillis(),
                                    )
                                runCatching {
                                    chat.sendWithFeatures(
                                        text = "Marked ${request.title} sent",
                                        peer = peer,
                                        features = ChatFeatures(collabObj = patch),
                                        silent = true,
                                    )
                                    scope.launch { chat.synchronize() }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("payment-mark-sent-button"),
                        ) {
                            Text(stringResource(R.string.tab_split_mark_sent))
                        }
                    }
                }
            } else if (isCreditor) {
                val peerName = chat.name(peer)
                val statusLine =
                    paymentRequestCreditorStatus(settlementState, claimedRail, peerName)
                Text(
                    statusLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        val baseObj =
                            liveCollab
                                ?: TabSplitCollabCodec.createSplitObject(
                                    splitId = request.splitId,
                                    title = request.title,
                                    currency = request.currency,
                                    totalMinor = request.amountMinor,
                                    creditorId = selfId.toString(),
                                    sharesMinor = mapOf(peer.toString() to request.amountMinor),
                                    groupId = request.groupId,
                                    nowMs = System.currentTimeMillis(),
                                )
                        val targetGroup = groupUuid?.let { chat.groups?.group(it) }
                        sendConfirmPaidUpdate(
                            chat = chat,
                            existing = baseObj,
                            debtorId = peer,
                            groupsSession = chat.groups,
                            group = targetGroup,
                            scope = scope,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("payment-confirm-paid-button"),
                ) {
                    Text(stringResource(R.string.tab_split_confirm_paid))
                }
            }
        }
    }
}

private data class PaymentRequestCardState(
    val groupUuid: UUID?,
    val identityLocked: Boolean,
    val liveCollab: CollabWireObject?,
    val settlementState: TabSettlementState,
    val claimedRail: String?,
    val rankedRails: List<PaymentRail>,
)

@Composable
private fun rememberPaymentRequestCardState(
    chat: ChatSession,
    vault: VaultStore?,
    peer: UUID,
    selfId: UUID,
    request: PaymentRequestPayload,
    outgoing: Boolean,
): PaymentRequestCardState {
    val isDebtor = !outgoing
    val debtorIdStr = if (isDebtor) selfId.toString() else peer.toString()
    val groupUuid = request.groupId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    val identityLocked =
        remember(chat.revision, request.creditorId, peer, isDebtor, vault) {
            isPaymentRequestIdentityLocked(
                vault = vault,
                peer = peer,
                creditorId = request.creditorId,
                isDebtor = isDebtor,
            )
        }
    val liveCollab =
        remember(chat.revision, request.splitId, groupUuid, peer) {
            vault?.let {
                VipiCollabStore.findTabSplit(
                    vault = it,
                    splitId = request.splitId,
                    preferredRef = ConversationRef.Direct(peer),
                    groupId = groupUuid,
                )
            }
        }
    val settlementState =
        resolveLivePaymentRequestStatus(request, outgoing, peer, selfId, liveCollab)
    val claimedRail =
        liveCollab
            ?.takeIf { matchesAuthorizedPaymentRequestTerms(request, outgoing, peer, selfId, it) }
            ?.let { TabSplitCollabCodec.claimedRailWire(it, debtorIdStr) }
    val ownRails =
        remember(chat.revision, vault) {
            vault?.let { PeerPaymentProfileStore.readOwnConfig(it).rails }.orEmpty()
        }
    val rankedRails =
        remember(request.creditorRails, ownRails, request.currency) {
            PaymentDeepLinkBuilder.rankRailsForDebtor(
                creditorRails = request.creditorRails,
                debtorRails = ownRails,
                splitCurrency = request.currency,
            )
        }
    return PaymentRequestCardState(
        groupUuid = groupUuid,
        identityLocked = identityLocked,
        liveCollab = liveCollab,
        settlementState = settlementState,
        claimedRail = claimedRail,
        rankedRails = rankedRails,
    )
}

internal fun matchesAuthorizedPaymentRequestTerms(
    request: PaymentRequestPayload,
    outgoing: Boolean,
    peer: UUID,
    accountId: UUID,
    liveCollab: CollabWireObject?,
): Boolean {
    if (
        !PeerPaymentProfileStore.isAuthorizedPaymentRequest(
            request = request,
            outgoing = outgoing,
            peer = peer,
            accountId = accountId,
        ) || liveCollab == null || liveCollab.kind != CollabKind.TAB_SPLIT
    ) {
        return false
    }
    val expectedCreditor = if (outgoing) accountId else peer
    val debtorKey = (if (outgoing) peer else accountId).toString().lowercase()
    val liveCreditor =
        TabSplitCollabCodec.creditorId(liveCollab)?.let(::parseCanonicalUuid) ?: return false
    if (liveCreditor != expectedCreditor) return false
    if (!TabSplitCollabCodec.currency(liveCollab).equals(request.currency, ignoreCase = true)) {
        return false
    }
    return TabSplitCollabCodec.sharesMinor(liveCollab)[debtorKey] == request.amountMinor
}

internal fun resolveLivePaymentRequestStatus(
    request: PaymentRequestPayload,
    outgoing: Boolean,
    peer: UUID,
    accountId: UUID,
    liveCollab: CollabWireObject?,
): TabSettlementState {
    if (
        !matchesAuthorizedPaymentRequestTerms(
            request = request,
            outgoing = outgoing,
            peer = peer,
            accountId = accountId,
            liveCollab = liveCollab,
        )
    ) {
        return TabSettlementState.OPEN
    }
    val debtorKey = (if (outgoing) peer else accountId).toString().lowercase()
    return TabSplitCollabCodec.settlementState(liveCollab!!, debtorKey)
}

internal fun isPaymentRequestIdentityLocked(
    vault: VaultStore?,
    peer: UUID,
    creditorId: String,
    isDebtor: Boolean,
): Boolean {
    if (!isDebtor) return false
    val creditorUuid = parseCanonicalUuid(creditorId)
    if (creditorUuid == null || creditorUuid != peer) return true
    if (vault == null) return false
    return PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, peer)
}

@Composable
private fun PaymentPayRailButton(amtText: String, railName: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag("payment-pay-button")) {
        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
        Text(" " + stringResource(R.string.tab_split_pay_on_rail, amtText, railName))
    }
}

@Composable
private fun paymentRequestCreditorStatus(
    settlementState: TabSettlementState,
    claimedRail: String?,
    peerName: String,
): String =
    if (settlementState == TabSettlementState.CLAIMED_PAID) {
        val via = claimedRail?.let { PaymentRailKind.fromWire(it)?.displayName }
        if (via != null) stringResource(R.string.tab_split_peer_marked_sent_via, peerName, via)
        else stringResource(R.string.tab_split_peer_marked_sent, peerName)
    } else {
        stringResource(R.string.tab_split_waiting_on_peer, peerName)
    }

private fun sendConfirmPaidUpdate(
    chat: ChatSession,
    existing: CollabWireObject,
    debtorId: UUID,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    scope: CoroutineScope,
) {
    val selfId = chat.profile?.id ?: return
    val patch =
        TabSplitCollabCodec.buildConfirmPaidPatch(
            existing = existing,
            creditorId = selfId.toString(),
            debtorId = debtorId.toString(),
            nowMs = System.currentTimeMillis(),
        )
    runCatching {
        chat.sendWithFeatures(
            text = "Confirmed payment for ${existing.title}",
            peer = debtorId,
            features = ChatFeatures(collabObj = patch),
            silent = true,
        )
    }
    scope.launch {
        if (groupsSession != null && group != null) {
            suspendRunCatching {
                groupsSession.send(
                    group = group,
                    text = "Confirmed payment for ${existing.title}",
                    features = ChatFeatures(collabObj = patch),
                    silent = true,
                )
            }
        }
        chat.synchronize()
    }
}

private fun launchPaymentDeepLink(context: Context, spec: PaymentActionSpec) {
    val primary = spec.deepLinkUrl
    val opened =
        if (primary != null) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(primary))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
                .isSuccess
        } else false
    if (!opened && spec.fallbackWebUrl != null) {
        val fallbackOpened = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(spec.fallbackWebUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .isSuccess
        if (fallbackOpened) return
    }
    if (!opened) {
        copyToClipboard(context, spec.copyText)
        Toast.makeText(context, R.string.tab_split_copied_toast, Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Payment handle", text))
}
