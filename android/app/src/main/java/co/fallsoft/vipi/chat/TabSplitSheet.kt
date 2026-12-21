package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsV2Policy
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class TabSplitParticipant(
    val id: UUID,
    val name: String,
    val isSelf: Boolean,
)

internal enum class TabSplitMode {
    EQUAL,
    CUSTOM,
    RECEIPT,
}

/**
 * Calm three-mode Tab Split modal sheet (`Equal` / `Custom` / `Receipt`) shared by 1:1 chats, Group
 * chats, and `FullScreenPhotoViewer`'s `"Split receipt?"` entry point.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TabSplitSheet(
    chat: ChatSession,
    participants: List<TabSplitParticipant>,
    group: GroupSnapshot? = null,
    groupsSession: GroupsSession? = null,
    initialReceipt: ParsedReceipt? = null,
    scope: CoroutineScope,
    onCompleted: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val vault = chat.streakVault
    val selfId = chat.profile?.id ?: return
    val ownConfig =
        remember(vault, chat.revision) {
            vault?.let { PeerPaymentProfileStore.readOwnConfig(it) }
                ?: PeerPaymentProfileStore.OwnPaymentProfileConfig()
        }
    var showManageHandles by remember { mutableStateOf(false) }
    var mode by
        remember(initialReceipt) {
            mutableStateOf(if (initialReceipt != null) TabSplitMode.RECEIPT else TabSplitMode.EQUAL)
        }
    var title by
        remember(initialReceipt) {
            mutableStateOf(
                if (initialReceipt != null)
                    context.getString(R.string.tab_split_receipt_default_title)
                else ""
            )
        }
    var currency by
        remember(initialReceipt, ownConfig.defaultCurrency) {
            mutableStateOf(initialReceipt?.currency ?: ownConfig.defaultCurrency)
        }
    var totalInput by
        remember(initialReceipt) {
            mutableStateOf(
                initialReceipt
                    ?.computedTotalMinor
                    ?.takeIf { it > 0L }
                    ?.let {
                        PaymentDeepLinkBuilder.formatDecimalAmount(it, initialReceipt.currency)
                    } ?: ""
            )
        }
    val boundedParticipants =
        remember(participants) { participants.take(GroupsV2Policy.MAX_TAB_SPLIT_PARTICIPANTS) }
    var selectedIds by
        remember(boundedParticipants) {
            mutableStateOf(boundedParticipants.map { it.id }.toSet())
        }

    // Custom mode state (exact amounts vs share multipliers)
    var customByWeights by remember { mutableStateOf(false) }
    val customInputs =
        remember(boundedParticipants) {
            mutableStateMapOf<UUID, String>().apply {
                boundedParticipants.forEach { put(it.id, if (customByWeights) "1" else "") }
            }
        }

    // Receipt mode state
    var receiptItems by remember(initialReceipt) { mutableStateOf(initialReceipt?.items.orEmpty()) }
    var taxInput by
        remember(initialReceipt) {
            mutableStateOf(
                initialReceipt
                    ?.taxMinor
                    ?.takeIf { it > 0L }
                    ?.let {
                        PaymentDeepLinkBuilder.formatDecimalAmount(it, initialReceipt.currency)
                    } ?: ""
            )
        }
    var tipInput by
        remember(initialReceipt) {
            mutableStateOf(
                initialReceipt
                    ?.tipMinor
                    ?.takeIf { it > 0L }
                    ?.let {
                        PaymentDeepLinkBuilder.formatDecimalAmount(it, initialReceipt.currency)
                    } ?: ""
            )
        }
    var serviceInput by
        remember(initialReceipt) {
            mutableStateOf(
                initialReceipt
                    ?.serviceMinor
                    ?.takeIf { it > 0L }
                    ?.let {
                        PaymentDeepLinkBuilder.formatDecimalAmount(it, initialReceipt.currency)
                    } ?: ""
            )
        }
    val itemClaims =
        remember(initialReceipt, boundedParticipants) {
            mutableStateMapOf<String, Set<String>>().apply {
                val all = boundedParticipants.map { it.id.toString() }.toSet()
                initialReceipt?.items.orEmpty().forEach { put(it.id, all) }
            }
        }
    var newItemLabel by remember { mutableStateOf("") }
    var newItemPrice by remember { mutableStateOf("") }

    val computedShares: Map<String, Long> =
        computeTabSplitShares(
            TabSplitShareInputs(
                mode = mode,
                totalInput = totalInput,
                currency = currency,
                boundedParticipants = boundedParticipants,
                selectedIds = selectedIds,
                selfId = selfId,
                customByWeights = customByWeights,
                customInputs = customInputs,
                receiptItems = receiptItems,
                itemClaims = itemClaims,
                taxInput = taxInput,
                tipInput = tipInput,
                serviceInput = serviceInput,
            )
        )
    val effectiveTotalMinor = computedShares.values.sum()
    val hasDebtorShare = computedShares.any { (id, amt) -> id != selfId.toString() && amt > 0L }
    val allOwnRails =
        remember(vault, chat.revision) {
            vault?.let { PeerPaymentProfileStore.railsForOutboundSplit(it) }.orEmpty()
        }
    val ownRails =
        remember(allOwnRails, currency) { compatibleOutboundRails(allOwnRails, currency) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("tab-split-sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.tab_split_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                        TabSplitMode.EQUAL to R.string.tab_split_mode_equal,
                        TabSplitMode.CUSTOM to R.string.tab_split_mode_custom,
                        TabSplitMode.RECEIPT to R.string.tab_split_mode_receipt,
                    )
                    .forEach { (m, labelRes) ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.testTag("tab-split-mode-${m.name.lowercase()}"),
                        )
                    }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.replace("\n", " ").take(80) },
                label = { Text(stringResource(R.string.tab_split_title_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("tab-split-title-input"),
            )

            TabSplitCurrencySelectorRow(
                currency = currency,
                onSelectCurrency = { code ->
                    val next =
                        resolveCurrencySwitch(
                            currentCurrency = currency,
                            nextCurrency = code,
                            receiptItems = receiptItems,
                        )
                    if (next.exponentChanged) {
                        totalInput = ""
                        taxInput = ""
                        tipInput = ""
                        serviceInput = ""
                        newItemPrice = ""
                        if (!customByWeights) {
                            boundedParticipants.forEach { customInputs[it.id] = "" }
                        }
                    }
                    if (next.clearReceiptItems) {
                        receiptItems = emptyList()
                        itemClaims.clear()
                    }
                    if (next.clearTaxAndTipInputs) {
                        taxInput = ""
                        tipInput = ""
                    }
                    if (next.clearServiceInput) {
                        serviceInput = ""
                    }
                    currency = code
                },
            )

            when (mode) {
                TabSplitMode.EQUAL -> {
                    OutlinedTextField(
                        value = totalInput,
                        onValueChange = { totalInput = it },
                        label = { Text(stringResource(R.string.tab_split_total_label, currency)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag("tab-split-amount-input"),
                    )
                    Text(
                        stringResource(R.string.tab_split_split_between),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        boundedParticipants.forEach { p ->
                            val selected = p.id in selectedIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedIds =
                                        when {
                                            selected && selectedIds.size > 1 -> selectedIds - p.id
                                            !selected &&
                                                selectedIds.size <
                                                    GroupsV2Policy.MAX_TAB_SPLIT_PARTICIPANTS ->
                                                selectedIds + p.id
                                            else -> selectedIds
                                        }
                                },
                                label = { Text(p.name) },
                            )
                        }
                    }
                }
                TabSplitMode.CUSTOM -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !customByWeights,
                            onClick = { customByWeights = false },
                            label = { Text(stringResource(R.string.tab_split_exact_amounts)) },
                        )
                        FilterChip(
                            selected = customByWeights,
                            onClick = {
                                customByWeights = true
                                boundedParticipants.forEach { p ->
                                    if (customInputs[p.id].isNullOrBlank()) customInputs[p.id] = "1"
                                }
                            },
                            label = { Text(stringResource(R.string.tab_split_shares_label)) },
                        )
                    }
                    if (customByWeights) {
                        OutlinedTextField(
                            value = totalInput,
                            onValueChange = { totalInput = it },
                            label = {
                                Text(stringResource(R.string.tab_split_total_label, currency))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    boundedParticipants.forEach { p ->
                        OutlinedTextField(
                            value = customInputs[p.id].orEmpty(),
                            onValueChange = { customInputs[p.id] = it },
                            label = {
                                Text(
                                    if (customByWeights)
                                        stringResource(
                                            R.string.tab_split_person_shares_hint,
                                            p.name,
                                        )
                                    else "${p.name} ($currency)"
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                TabSplitMode.RECEIPT -> {
                    receiptItems.forEach { item ->
                        val claimants = itemClaims[item.id].orEmpty()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(Modifier.fillMaxWidth()) {
                                    Text(
                                        item.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        PaymentDeepLinkBuilder.formatDisplayAmount(
                                            item.amountMinor,
                                            currency,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    boundedParticipants.forEach { p ->
                                        val pid = p.id.toString()
                                        val active = pid in claimants
                                        FilterChip(
                                            selected = active,
                                            onClick = {
                                                val next =
                                                    if (active && claimants.size > 1)
                                                        claimants - pid
                                                    else claimants + pid
                                                itemClaims[item.id] = next
                                            },
                                            label = { Text(p.name) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = newItemLabel,
                            onValueChange = { newItemLabel = it },
                            label = { Text(stringResource(R.string.tab_split_add_item_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                        )
                        OutlinedTextField(
                            value = newItemPrice,
                            onValueChange = { newItemPrice = it },
                            label = { Text(stringResource(R.string.tab_split_price_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(0.8f),
                        )
                        TextButton(
                            onClick = {
                                val minor =
                                    TabSplitCalculator.parseMajorInputToMinor(
                                        newItemPrice,
                                        currency,
                                    ) ?: return@TextButton
                                val lbl =
                                    newItemLabel.trim().ifBlank {
                                        context.getString(
                                            R.string.tab_split_item_numbered,
                                            receiptItems.size + 1,
                                        )
                                    }
                                val id = "manual-${UUID.randomUUID()}"
                                receiptItems =
                                    receiptItems + ParsedReceiptLineItem(id, lbl, minor, currency)
                                itemClaims[id] =
                                    boundedParticipants.map { it.id.toString() }.toSet()
                                newItemLabel = ""
                                newItemPrice = ""
                            }
                        ) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription =
                                    stringResource(R.string.tab_split_add_item_label),
                            )
                        }
                    }
                    TabSplitReceiptExtrasFields(
                        currency = currency,
                        taxInput = taxInput,
                        onTaxChange = { taxInput = it },
                        tipInput = tipInput,
                        onTipChange = { tipInput = it },
                        serviceInput = serviceInput,
                        onServiceChange = { serviceInput = it },
                    )
                }
            }

            if (effectiveTotalMinor > 0L) {
                TabSplitSummaryBlock(
                    effectiveTotalMinor = effectiveTotalMinor,
                    currency = currency,
                    participants = boundedParticipants,
                    computedShares = computedShares,
                )
            }

            TabSplitPaymentHandlesRow(
                ownRails = ownRails,
                hasSavedHandles = allOwnRails.isNotEmpty(),
                currency = currency,
                onClick = { if (vault != null) showManageHandles = true },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel_action))
                }
                Button(
                    onClick = {
                        val cleanTitle =
                            title.trim().ifBlank {
                                context.getString(R.string.plans_badge_tab_split)
                            }
                        scope.launch {
                            try {
                                if (group != null && groupsSession != null) {
                                    TabSplitDispatcher.dispatchGroupSplit(
                                        chat = chat,
                                        groupsSession = groupsSession,
                                        group = group,
                                        title = cleanTitle,
                                        currency = currency,
                                        sharesMinor = computedShares,
                                        creditorRails = ownRails,
                                    )
                                } else {
                                    val peerId =
                                        boundedParticipants.firstOrNull { !it.isSelf }?.id
                                            ?: return@launch
                                    TabSplitDispatcher.dispatchDirectSplit(
                                        chat = chat,
                                        peer = peerId,
                                        title = cleanTitle,
                                        currency = currency,
                                        sharesMinor = computedShares,
                                        creditorRails = ownRails,
                                    )
                                }
                                onDismiss()
                                onCompleted()
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (failure: Exception) {
                                onError(ChatSession.explanation(context, failure))
                            }
                        }
                    },
                    enabled = effectiveTotalMinor > 0L && hasDebtorShare && chat.ready,
                    modifier = Modifier.testTag("tab-split-send-button"),
                ) {
                    Text(stringResource(R.string.tab_split_send_action))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showManageHandles && vault != null) {
        PaymentProfileSettingsSheet(
            vault = vault,
            onChanged = { chat.bumpRevision() },
            onDismiss = { showManageHandles = false },
        )
    }
}

private data class TabSplitShareInputs(
    val mode: TabSplitMode,
    val totalInput: String,
    val currency: String,
    val boundedParticipants: List<TabSplitParticipant>,
    val selectedIds: Set<UUID>,
    val selfId: UUID,
    val customByWeights: Boolean,
    val customInputs: Map<UUID, String>,
    val receiptItems: List<ParsedReceiptLineItem>,
    val itemClaims: Map<String, Set<String>>,
    val taxInput: String,
    val tipInput: String,
    val serviceInput: String,
)

private fun computeTabSplitShares(inputs: TabSplitShareInputs): Map<String, Long> =
    with(inputs) {
        when (mode) {
            TabSplitMode.EQUAL -> {
                val totalMinor =
                    TabSplitCalculator.parseMajorInputToMinor(totalInput, currency) ?: 0L
                val chosen =
                    boundedParticipants.filter { it.id in selectedIds }.map { it.id.toString() }
                TabSplitCalculator.computeEqualShares(totalMinor, chosen, selfId.toString())
            }
            TabSplitMode.CUSTOM -> {
                if (customByWeights) {
                    val totalMinor =
                        TabSplitCalculator.parseMajorInputToMinor(totalInput, currency) ?: 0L
                    val weights = boundedParticipants.associate { p ->
                        val w = customInputs[p.id]?.trim()?.toDoubleOrNull() ?: 0.0
                        p.id.toString() to w
                    }
                    TabSplitCalculator.computeWeightedShares(totalMinor, weights)
                } else {
                    boundedParticipants
                        .mapNotNull { p ->
                            val amt =
                                TabSplitCalculator.parseMajorInputToMinor(
                                    customInputs[p.id].orEmpty(),
                                    currency,
                                )
                            if (amt != null && amt > 0L) p.id.toString() to amt else null
                        }
                        .toMap()
                }
            }
            TabSplitMode.RECEIPT -> {
                val taxMinor = TabSplitCalculator.parseMajorInputToMinor(taxInput, currency) ?: 0L
                val tipMinor = TabSplitCalculator.parseMajorInputToMinor(tipInput, currency) ?: 0L
                val svcMinor =
                    TabSplitCalculator.parseMajorInputToMinor(serviceInput, currency) ?: 0L
                TabSplitCalculator.computeReceiptShares(
                        items = receiptItems,
                        claimsByItemId = itemClaims,
                        taxMinor = taxMinor,
                        tipMinor = tipMinor,
                        serviceMinor = svcMinor,
                        fallbackParticipants = boundedParticipants.map { it.id.toString() },
                        creditorId = selfId.toString(),
                    )
                    .mapValues { it.value.totalMinor }
            }
        }
    }

internal data class CurrencySwitchOutcome(
    val exponentChanged: Boolean,
    val clearReceiptItems: Boolean,
    val clearTaxAndTipInputs: Boolean,
    val clearServiceInput: Boolean,
)

internal fun resolveCurrencySwitch(
    currentCurrency: String,
    nextCurrency: String,
    receiptItems: List<ParsedReceiptLineItem>,
): CurrencySwitchOutcome {
    val exponentChanged =
        PaymentDeepLinkBuilder.minorUnitDigits(currentCurrency) !=
            PaymentDeepLinkBuilder.minorUnitDigits(nextCurrency)
    val clearReceiptItems = receiptItems.any {
        !it.currency.equals(nextCurrency, ignoreCase = true)
    }
    val clearExtras = exponentChanged || clearReceiptItems
    return CurrencySwitchOutcome(
        exponentChanged = exponentChanged,
        clearReceiptItems = clearReceiptItems,
        clearTaxAndTipInputs = clearExtras,
        clearServiceInput = clearExtras,
    )
}

@Composable
private fun TabSplitCurrencySelectorRow(currency: String, onSelectCurrency: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PaymentDeepLinkBuilder.SUPPORTED_CURRENCIES.forEach { code ->
            FilterChip(
                selected = currency == code,
                onClick = { if (code != currency) onSelectCurrency(code) },
                label = { Text(code) },
            )
        }
    }
}

@Composable
private fun TabSplitReceiptExtrasFields(
    currency: String,
    taxInput: String,
    onTaxChange: (String) -> Unit,
    tipInput: String,
    onTipChange: (String) -> Unit,
    serviceInput: String,
    onServiceChange: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = taxInput,
            onValueChange = onTaxChange,
            label = { Text(stringResource(R.string.tab_split_tax_label, currency)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = tipInput,
            onValueChange = onTipChange,
            label = { Text(stringResource(R.string.tab_split_tip_label, currency)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
        )
    }
    OutlinedTextField(
        value = serviceInput,
        onValueChange = onServiceChange,
        label = { Text(stringResource(R.string.tab_split_service_label, currency)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().testTag("tab-split-service-input"),
    )
}

@Composable
private fun TabSplitSummaryBlock(
    effectiveTotalMinor: Long,
    currency: String,
    participants: List<TabSplitParticipant>,
    computedShares: Map<String, Long>,
) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(
                R.string.tab_split_summary_total,
                PaymentDeepLinkBuilder.formatDisplayAmount(effectiveTotalMinor, currency),
            ),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        participants.forEach { p ->
            val amt = computedShares[p.id.toString()] ?: 0L
            if (amt > 0L) {
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        p.name,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        PaymentDeepLinkBuilder.formatDisplayAmount(amt, currency),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

internal fun compatibleOutboundRails(
    rails: List<PaymentRail>,
    currency: String,
): List<PaymentRail> = rails.filter { PaymentDeepLinkBuilder.isCurrencyCompatible(it, currency) }

@Composable
private fun TabSplitPaymentHandlesRow(
    ownRails: List<PaymentRail>,
    hasSavedHandles: Boolean,
    currency: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .testTag("tab-split-payment-handles-row"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        ownRails.isNotEmpty() ->
                            stringResource(
                                R.string.tab_split_pay_via,
                                ownRails.joinToString(", ") { it.kind.displayName },
                            )
                        hasSavedHandles ->
                            stringResource(R.string.tab_split_no_handle_for_currency, currency)
                        else -> stringResource(R.string.tab_split_no_handle_saved)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("tab-split-pay-via-text"),
                )
                Text(
                    stringResource(R.string.tab_split_manage_handles_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
