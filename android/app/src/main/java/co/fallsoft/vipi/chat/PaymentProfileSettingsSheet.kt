package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val SUPPORTED_PAYMENT_CURRENCIES = PaymentDeepLinkBuilder.SUPPORTED_CURRENCIES

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaymentDefaultCurrencySection(defaultCurrency: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.payment_default_currency),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SUPPORTED_PAYMENT_CURRENCIES.forEach { code ->
                FilterChip(
                    selected = defaultCurrency == code,
                    onClick = { onSelect(code) },
                    label = { Text(code) },
                )
            }
        }
    }
}

internal fun formatPaymentProfileSummary(
    config: PeerPaymentProfileStore.OwnPaymentProfileConfig,
    resources: android.content.res.Resources,
): String {
    if (config.scope == PaymentProfileScope.OFF || config.rails.isEmpty()) {
        return if (config.rails.isEmpty()) resources.getString(R.string.payment_scope_off)
        else resources.getString(R.string.payment_summary_off_saved, config.rails.size)
    }
    val scopeText =
        when (config.scope) {
            PaymentProfileScope.OFF -> resources.getString(R.string.payment_scope_off)
            PaymentProfileScope.ON_SPLIT_ONLY ->
                resources.getString(R.string.payment_scope_on_split_short)
            PaymentProfileScope.TRUSTED_CONTACTS ->
                resources.getString(R.string.payment_scope_trusted)
        }
    return "${config.rails.size} · $scopeText"
}

/**
 * Settings → Payment Handles modal sheet managing encrypted local payment rails, 3-tier E2EE
 * visibility scope (`OFF` / `ON_SPLIT_ONLY` / `TRUSTED_CONTACTS`), strict anti-phishing handle
 * validation, and clear-all tombstone emission.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PaymentProfileSettingsSheet(
    vault: VaultStore,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    var scope by remember(vault) { mutableStateOf(PaymentProfileScope.OFF) }
    var defaultCurrency by remember(vault) { mutableStateOf("USD") }
    var rails by remember(vault) { mutableStateOf<List<PaymentRail>>(emptyList()) }
    var loadDone by remember(vault) { mutableStateOf(false) }
    LaunchedEffect(vault) {
        val loaded = withContext(Dispatchers.IO) { PeerPaymentProfileStore.readOwnConfig(vault) }
        scope = loaded.scope
        defaultCurrency = loaded.defaultCurrency
        rails = loaded.rails
        loadDone = true
    }
    if (!loadDone) return
    var selectedKind by remember { mutableStateOf(PaymentRailKind.VENMO) }
    var handleInput by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun persist(
        nextScope: PaymentProfileScope = scope,
        nextCurrency: String = defaultCurrency,
        nextRails: List<PaymentRail> = rails,
    ) {
        val saved =
            PeerPaymentProfileStore.saveOwnConfig(
                vault = vault,
                scope = nextScope,
                defaultCurrency = nextCurrency,
                rails = nextRails,
            )
        scope = saved.scope
        defaultCurrency = saved.defaultCurrency
        rails = saved.rails
        onChanged()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("payment-profile-settings-sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        stringResource(R.string.payment_handles_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    co.fallsoft.vipi.ui.VipiBrandText(
                        stringResource(R.string.payment_handles_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.payment_sharing_visibility),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                listOf(
                        PaymentProfileScope.OFF to R.string.payment_scope_off,
                        PaymentProfileScope.ON_SPLIT_ONLY to R.string.payment_scope_on_split,
                        PaymentProfileScope.TRUSTED_CONTACTS to R.string.payment_scope_trusted,
                    )
                    .forEach { (option, titleRes) ->
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { persist(nextScope = option) }
                                    .padding(vertical = 4.dp)
                                    .testTag("payment-scope-${option.wire}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = scope == option,
                                onClick = { persist(nextScope = option) },
                            )
                            Text(
                                stringResource(titleRes),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
            }

            PaymentDefaultCurrencySection(
                defaultCurrency = defaultCurrency,
                onSelect = { persist(nextCurrency = it) },
            )

            HorizontalDivider()

            val removeHandleDesc = stringResource(R.string.payment_remove_handle_desc)
            if (rails.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.payment_saved_handles_count, rails.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                val cleared = PeerPaymentProfileStore.clearOwnRails(vault)
                                rails = cleared.rails
                                onChanged()
                            },
                            modifier = Modifier.testTag("payment-clear-all"),
                        ) {
                            Text(
                                stringResource(R.string.payment_clear_all),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    rails.forEach { rail ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${rail.kind.displayName} · ${rail.currency}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        rail.handle,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    if (rail.kind.isPiiCopyOnly) {
                                        Text(
                                            stringResource(R.string.payment_copy_only_tag),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        persist(
                                            nextRails =
                                                rails.filterNot {
                                                    it.kind == rail.kind && it.handle == rail.handle
                                                }
                                        )
                                    }
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = removeHandleDesc,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.payment_add_handle),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaymentRailKind.entries.forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = {
                                selectedKind = kind
                                validationError = null
                            },
                            label = { Text(kind.displayName) },
                        )
                    }
                }
                if (selectedKind.isPiiCopyOnly) {
                    co.fallsoft.vipi.ui.VipiBrandText(
                        stringResource(R.string.payment_pii_disclosure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val handleFieldLabel =
                    stringResource(R.string.payment_handle_field_label, selectedKind.displayName)
                val invalidCopy = stringResource(R.string.payment_handle_invalid)
                OutlinedTextField(
                    value = handleInput,
                    onValueChange = {
                        handleInput = it
                        validationError = null
                    },
                    label = { Text(handleFieldLabel) },
                    placeholder = { Text(selectedKind.placeholder) },
                    isError = validationError != null,
                    supportingText = validationError?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("payment-handle-input"),
                )
                Button(
                    onClick = {
                        val valid =
                            PaymentHandleValidator.normalizeAndValidateUserInput(
                                selectedKind,
                                handleInput,
                            )
                        if (valid == null) {
                            validationError = invalidCopy
                            return@Button
                        }
                        val nextScope =
                            if (scope == PaymentProfileScope.OFF) PaymentProfileScope.ON_SPLIT_ONLY
                            else scope
                        val nextRails =
                            rails +
                                PaymentRail(
                                    kind = selectedKind,
                                    handle = valid,
                                    currency = selectedKind.defaultCurrency,
                                    priority = rails.size + 1,
                                )
                        persist(nextScope = nextScope, nextRails = nextRails)
                        handleInput = ""
                        validationError = null
                    },
                    enabled = handleInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("payment-add-button"),
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(" ${stringResource(R.string.payment_add_handle)}")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
