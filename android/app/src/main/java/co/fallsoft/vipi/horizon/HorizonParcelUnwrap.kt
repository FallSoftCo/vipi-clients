package co.fallsoft.vipi.horizon

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMark
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

/** Callbacks for the transient First-Friday `Parcel` Horizon badge & unwrap playground. */
data class HorizonParcelActions(
    val onUnwrap: () -> Unit = {},
    val onSelectCard: (Int) -> Unit = {},
    val onTryCard: (String) -> Unit = {},
    val onDismissPermanently: () -> Unit = {},
    val onCompletePermanently: () -> Unit = {},
    val onAcknowledgeArchiveNote: () -> Unit = {},
)

/**
 * Prominent Guava & Ink wrapped First-Friday `Parcel` resting on the Floor `+0.5` Horizon meadow.
 * Only renders while `session.isMountedInHorizon == true`; vanishes completely on 1-tap dismiss.
 */
@Composable
fun HorizonWrappedParcelBadge(
    session: HorizonParcelSessionState,
    expandFraction: Float,
    actions: HorizonParcelActions,
    modifier: Modifier = Modifier,
    reduceMotionOverride: Boolean? = null,
) {
    val parcel = session.parcel
    if (!session.isMountedInHorizon || parcel == null) return

    val palette = vipiPalette()
    val view = LocalView.current
    val systemMotion = rememberVipiMotionEnabled()
    val motionEnabled = if (reduceMotionOverride != null) !reduceMotionOverride else systemMotion
    val summary = remember(parcel) { parcel.toSummary() }
    val sealScale by
        animateFloatAsState(
            targetValue = if (session.waxSealPopAnimated && motionEnabled) 1.08f else 1f,
            animationSpec = VipiMotion.bouncyMicroSpec(motionEnabled),
            label = "ParcelWaxSealScale",
        )
    val a11yDescription = stringResource(R.string.horizon_parcel_badge_a11y, summary.title)
    val subtitle = stringResource(R.string.horizon_parcel_try_subtitle, summary.cardCount)
    val unwrapLabel = stringResource(R.string.horizon_parcel_badge_unwrap)
    val compact = expandFraction < 0.35f

    Surface(
        shape = RoundedCornerShape(if (compact) 18.dp else 22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.outgoingOutline),
        shadowElevation = if (compact) 1.dp else 3.dp,
        modifier =
            modifier
                .semantics(mergeDescendants = true) {
                    contentDescription = a11yDescription
                    role = Role.Button
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    VipiHaptics.selectionTick(view)
                    actions.onUnwrap()
                },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier.padding(
                    horizontal = if (compact) 12.dp else 14.dp,
                    vertical = if (compact) 7.dp else 10.dp,
                ),
        ) {
            // Gold-foil wax seal ornament (bouncyMicro strictly scoped to small ornament).
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(if (compact) 26.dp else 34.dp)
                        .scale(sealScale)
                        .clip(CircleShape)
                        .background(palette.practiceFill)
                        .border(1.dp, palette.outgoingOutline, CircleShape),
            ) {
                VipiMark(size = if (compact) 16 else 20)
            }

            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = summary.title,
                    color = palette.ink,
                    fontSize = if (compact) 13.sp else 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!compact) {
                    Text(
                        text = subtitle,
                        color = palette.secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(palette.action)
                        .padding(horizontal = 12.dp, vertical = if (compact) 4.dp else 6.dp),
            ) {
                Text(
                    text = unwrapLabel,
                    color = palette.onAction,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Transient First-Friday `Parcel` unwrap slot between Floor `+0.5` Horizon and `+1` Broadcasts.
 * Enforces `<= 3` hands-on try-it cards (`<= 60s`), 1-tap permanent dismiss/complete, `0` OS badge
 * delta, and `0` server telemetry.
 */
@Composable
fun HorizonParcelUnwrapSlot(
    session: HorizonParcelSessionState,
    actions: HorizonParcelActions,
    modifier: Modifier = Modifier,
    reduceMotionOverride: Boolean? = null,
) {
    val palette = vipiPalette()
    val systemMotion = rememberVipiMotionEnabled()
    val motionEnabled = if (reduceMotionOverride != null) !reduceMotionOverride else systemMotion
    val fadeSpec = VipiMotion.fadeSpec<Float>(motionEnabled)

    Column(modifier = modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = session.isMountedInHorizon && session.isUnwrapOpen,
            enter = fadeIn(fadeSpec),
            exit = fadeOut(fadeSpec),
        ) {
            HorizonParcelPlaygroundCard(
                session = session,
                actions = actions,
                motionEnabled = motionEnabled,
            )
        }

        AnimatedVisibility(
            visible = !session.isMountedInHorizon && session.showsQuietArchiveNote,
            enter = fadeIn(fadeSpec),
            exit = fadeOut(fadeSpec),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.subdued,
                border = BorderStroke(1.dp, palette.separator),
                modifier =
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable {
                        actions.onAcknowledgeArchiveNote()
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.horizon_parcel_archived_note),
                        color = palette.secondary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.horizon_parcel_done_action),
                        color = palette.action,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun HorizonParcelPlaygroundCard(
    session: HorizonParcelSessionState,
    actions: HorizonParcelActions,
    motionEnabled: Boolean,
) {
    val parcel = session.parcel ?: return
    val cards = session.visibleCards
    if (cards.isEmpty()) return

    val palette = vipiPalette()
    val view = LocalView.current
    val activeIdx = session.activeCardIndex.coerceIn(0, cards.lastIndex)
    val currentCard = cards[activeIdx]
    val isTried = currentCard.cardId in session.triedCardIds

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.outgoingOutline),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(32.dp)
                            .clip(CircleShape)
                            .background(palette.practiceFill)
                            .border(1.dp, palette.outgoingOutline, CircleShape),
                ) {
                    VipiMark(size = 18)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = parcel.title,
                        color = palette.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.horizon_parcel_try_subtitle, cards.size),
                        color = palette.secondary,
                        fontSize = 13.sp,
                    )
                }
                TextButton(
                    onClick = {
                        VipiHaptics.selectionTick(view)
                        actions.onDismissPermanently()
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = stringResource(R.string.horizon_parcel_dismiss_later),
                        color = palette.secondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizonParcelStepRail(
                cardCount = cards.size,
                activeIndex = activeIdx,
                triedCardIds = session.triedCardIds,
                cards = cards,
                onSelect = { idx ->
                    VipiHaptics.selectionTick(view)
                    actions.onSelectCard(idx)
                },
            )

            Spacer(Modifier.height(12.dp))
            HorizonParcelInteractiveMiniSandbox(
                card = currentCard,
                isTried = isTried,
                motionEnabled = motionEnabled,
                onTry = {
                    VipiHaptics.sendCommit(view)
                    actions.onTryCard(currentCard.cardId)
                },
            )

            Spacer(Modifier.height(14.dp))
            HorizonParcelFooterControls(
                activeIndex = activeIdx,
                totalCards = cards.size,
                onNextCard = {
                    VipiHaptics.selectionTick(view)
                    actions.onSelectCard(activeIdx + 1)
                },
                onCompletePermanently = {
                    VipiHaptics.sendCommit(view)
                    actions.onCompletePermanently()
                },
            )
        }
    }
}

@Composable
private fun HorizonParcelStepRail(
    cardCount: Int,
    activeIndex: Int,
    triedCardIds: Set<String>,
    cards: List<HorizonParcelCardSpec>,
    onSelect: (Int) -> Unit,
) {
    val palette = vipiPalette()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (idx in 0 until cardCount) {
            val selected = idx == activeIndex
            val done = cards[idx].cardId in triedCardIds
            val fill =
                when {
                    selected -> palette.action
                    done -> palette.practiceFill
                    else -> palette.separator
                }
            Box(
                modifier =
                    Modifier.weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(fill)
                        .clickable { onSelect(idx) }
            )
        }
        Text(
            text = stringResource(R.string.horizon_parcel_card_step, activeIndex + 1, cardCount),
            color = palette.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun HorizonParcelInteractiveMiniSandbox(
    card: HorizonParcelCardSpec,
    isTried: Boolean,
    motionEnabled: Boolean,
    onTry: () -> Unit,
) {
    val palette = vipiPalette()
    val badgeScale by
        animateFloatAsState(
            targetValue = if (isTried && motionEnabled) 1.04f else 1f,
            animationSpec = VipiMotion.bouncyMicroSpec(motionEnabled),
            label = "SandboxTriedBadge",
        )

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(palette.subdued)
                .border(1.dp, palette.separator, RoundedCornerShape(18.dp))
                .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = card.title,
                color = palette.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (isTried) {
                Box(
                    modifier =
                        Modifier.scale(badgeScale)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.practiceFill)
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = stringResource(R.string.horizon_parcel_tried_badge),
                        color = palette.practiceInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = card.prompt,
            color = palette.secondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onTry,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (isTried) palette.practiceInk else palette.action),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.heightIn(min = 44.dp),
        ) {
            Text(
                text =
                    if (isTried) stringResource(R.string.horizon_parcel_tried_badge)
                    else stringResource(R.string.horizon_parcel_try_action),
                color = if (isTried) palette.practiceInk else palette.action,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun HorizonParcelFooterControls(
    activeIndex: Int,
    totalCards: Int,
    onNextCard: () -> Unit,
    onCompletePermanently: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.horizon_parcel_archived_note),
            color = palette.secondary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        if (activeIndex < totalCards - 1) {
            Button(
                onClick = onNextCard,
                shape = RoundedCornerShape(14.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.action,
                        contentColor = palette.onAction,
                    ),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(
                    text = stringResource(R.string.horizon_parcel_next_card),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Button(
                onClick = onCompletePermanently,
                shape = RoundedCornerShape(14.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = palette.action,
                        contentColor = palette.onAction,
                    ),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(
                    text = stringResource(R.string.horizon_parcel_done_action),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
