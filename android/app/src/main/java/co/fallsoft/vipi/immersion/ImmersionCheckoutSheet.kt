package co.fallsoft.vipi.immersion

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import kotlinx.coroutines.launch

private fun Context.findHostActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.takeIf { it !== this }?.findHostActivity()
        else -> null
    }

/**
 * Native `<30s` single-sheet checkout for Unlimited Annual Immersion (`vipi.immersion.annual`).
 *
 * Invariants:
 * - Zero visible `X/100` meter or countdown badge anywhere.
 * - Localized Play Billing storefront annual price rendered prominently (`22.sp` SemiBold),
 *   strictly `>=` any optional subordinate monthly equivalent (`13.sp` Normal).
 * - Zero free-trial copy; compliance footer provides working Restore, Terms, Privacy, and Not now.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImmersionCheckoutSheet(
    controller: ImmersionQuotaController,
    onDismiss: () -> Unit = { controller.dismissCheckoutSheet() },
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val hostActivity = context.findHostActivity()
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val offer = controller.prefetchedOffer
    val rpcBusy = controller.checkoutBusy
    val ctaBusy = rpcBusy || controller.checkoutPurchasePending
    val statusRes = controller.checkoutStatusRes
    val openExternal: (String) -> Unit =
        onOpenUrl ?: { url -> runCatching { uriHandler.openUri(url) } }

    Dialog(
        onDismissRequest = { if (!rpcBusy) onDismiss() },
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = !rpcBusy,
                dismissOnClickOutside = false,
            ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().testTag("quota-checkout-sheet"),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(enabled = !rpcBusy, onClick = onDismiss)
            )
            Surface(
                modifier =
                    Modifier.widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                tonalElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.quota_checkout_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("quota-checkout-title"),
                    )
                    Text(
                        text = stringResource(R.string.quota_checkout_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CheckoutPriceCard(offer = offer)
                    Text(
                        text = stringResource(R.string.quota_checkout_free_features_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    statusRes?.let { resId ->
                        Text(
                            text = stringResource(resId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("quota-checkout-status"),
                        )
                    }
                    Button(
                        onClick = {
                            val activity = hostActivity ?: context.findHostActivity()
                            if (activity != null) {
                                scope.launch { controller.startAnnualPurchase(activity) }
                            } else {
                                scope.launch { controller.prefetchOffer() }
                            }
                        },
                        enabled = !ctaBusy,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("quota-checkout-purchase-cta"),
                    ) {
                        if (ctaBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text(
                                text =
                                    if (offer != null) {
                                        stringResource(
                                            R.string.quota_checkout_cta_with_price,
                                            offer.formattedPrice,
                                        )
                                    } else {
                                        stringResource(R.string.quota_checkout_cta_fallback)
                                    }
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        TextButton(
                            onClick = { scope.launch { controller.restorePurchases() } },
                            enabled = !rpcBusy,
                            modifier =
                                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("quota-checkout-restore"),
                        ) {
                            Text(stringResource(R.string.quota_checkout_restore))
                        }
                        TextButton(
                            onClick = { openExternal("https://mambovipi.app/terms.html") },
                            modifier =
                                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("quota-checkout-terms"),
                        ) {
                            Text(stringResource(R.string.nav_terms))
                        }
                        TextButton(
                            onClick = { openExternal("https://mambovipi.app/privacy.html") },
                            modifier =
                                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("quota-checkout-privacy"),
                        ) {
                            Text(stringResource(R.string.nav_privacy))
                        }
                        TextButton(
                            onClick = onDismiss,
                            enabled = !rpcBusy,
                            modifier =
                                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("quota-checkout-not-now"),
                        ) {
                            Text(stringResource(R.string.mambo_not_now))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutPriceCard(offer: AnnualOfferQuote?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (offer != null) {
                Text(
                    text =
                        stringResource(
                            R.string.quota_checkout_annual_price_line,
                            offer.formattedPrice,
                        ),
                    fontSize = ImmersionQuotaController.ANNUAL_PRICE_FONT_SP.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("quota-checkout-annual-price"),
                )
                offer.monthlyEquivFormatted?.let { monthly ->
                    Text(
                        text = stringResource(R.string.quota_checkout_monthly_equiv_line, monthly),
                        fontSize = ImmersionQuotaController.MONTHLY_EQUIV_FONT_SP.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("quota-checkout-monthly-equiv"),
                    )
                }
                Text(
                    text = stringResource(R.string.quota_checkout_billed_annually_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = stringResource(R.string.quota_checkout_price_unavailable_title),
                    fontSize = ImmersionQuotaController.ANNUAL_PRICE_FONT_SP.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("quota-checkout-price-fallback"),
                )
                Text(
                    text = stringResource(R.string.quota_checkout_price_unavailable_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Calm idle-break reflection card shown in Chats when `ImmersionTrendAdvisor` determines steady
 * organic immersion engagement (zero visible meter, zero urgency, escalating `7d -> 21d -> 45d ->
 * permanent` anti-nag backoff).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImmersionTrendAdvisorCard(
    onSeeUnlimited: () -> Unit,
    onNotNow: () -> Unit,
    onDontAskAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("quota-trend-advisor-card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.quota_trend_prompt_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.quota_trend_prompt_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(
                    onClick = onSeeUnlimited,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("quota-trend-see-unlimited"),
                ) {
                    Text(stringResource(R.string.quota_trend_see_unlimited))
                }
                OutlinedButton(
                    onClick = onNotNow,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("quota-trend-not-now"),
                ) {
                    Text(stringResource(R.string.mambo_not_now))
                }
                TextButton(
                    onClick = onDontAskAgain,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("quota-trend-dont-ask-again"),
                ) {
                    Text(stringResource(R.string.quota_trend_dont_ask_again))
                }
            }
        }
    }
}

/**
 * Subtle, calm paused indicator chip rendered on `101+` paused items only after a pause-wave
 * checkout dismissal (`Not now`). Never mimics a missing-model or translation-failure error icon.
 */
@Composable
internal fun QuotaPausedBubbleChip(
    itemId: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.quota_paused_subtle_chip)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier =
            modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics(mergeDescendants = true) {}
                .testTag("quota-paused-chip-$itemId"),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
