package co.fallsoft.vipi.broadcasts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSkyWash
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.time.Instant
import java.time.ZoneId
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/** Immutable UI projection driving Floor `+1 Broadcasts & Daily Rituals`. */
internal data class Floor1BroadcastsUiState(
    val deck: BroadcastDeckResult,
    val keepsakeLedger: RitualKeepsakeLedger = RitualKeepsakeLedger(),
    val selfUserId: String = "self",
    val nowMs: Long = System.currentTimeMillis(),
    val localZoneId: String = ZoneId.systemDefault().id,
    val aloneTimeActive: Boolean = false,
    val playingVoiceBroadcastId: String? = null,
    val initialComposerOpen: Boolean = false,
) {
    val localMinuteOfDay: Int
        get() {
            val zone =
                try {
                    ZoneId.of(localZoneId)
                } catch (_: Exception) {
                    ZoneId.of("UTC")
                }
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            return zdt.hour * 60 + zdt.minute
        }
}

/** User interaction callbacks emitted by [Floor1BroadcastsScreen]. */
internal data class Floor1BroadcastsActions(
    val onReturnToHorizon: () -> Unit = {},
    val onCardSeen: (String) -> Unit = {},
    val onSendPrivateDmReply: (String, String) -> Unit = { _, _ -> },
    val onToggleVoicePlayback: (String) -> Unit = {},
    val onPublishStatusNote: (String, String?) -> Unit = { _, _ -> },
    val onPublishVoicePostcard: (Long, List<Int>) -> Unit = { _, _ -> },
    val onPublishRitual: (GreetingRitualKind, String, String?) -> Unit = { _, _, _ -> },
    val onReciprocateRitual: (GreetingRitualKind, String?) -> Unit = { _, _ -> },
)

/**
 * Floor `+1` Broadcasts & Daily Rituals open-space horizontal stream (Guava & Ink aesthetic).
 *
 * Restraint & Spatial UX invariants:
 * - Renders directly across the **full open watercolor Solar Sky canvas** continuous with Floor
 *   `+0.5 Horizon` (`HorizonSceneGeometry.resolveSkyWash`) — never collated into a corner box.
 * - Each item is ONE quiet single-layer postcard floating in horizontally scrollable space (zero
 *   nested cards-in-cards, zero ALL-CAPS eyebrows, zero helper-subtitle clutter).
 */
@Composable
internal fun Floor1BroadcastsScreen(
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val isDark = palette.canvas.luminance() < 0.5f
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var composerOpen by remember { mutableStateOf(state.initialComposerOpen) }
    val cards = state.deck.cards
    val pagerState = rememberPagerState(pageCount = { cards.size.coerceAtLeast(1) })
    val skyWash =
        remember(
            state.localMinuteOfDay,
            isDark,
            state.aloneTimeActive,
            state.deck.activeRitualWindow,
        ) {
            HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay = state.localMinuteOfDay,
                darkTheme = isDark,
                aloneTimeActive = state.aloneTimeActive,
                activeRitualWindow = state.deck.activeRitualWindow.isActive,
                expandFraction = 1f,
            )
        }

    LaunchedEffect(pagerState.settledPage, cards.size) {
        val card = cards.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        when (card) {
            is BroadcastDeckCard.RitualClusterCard ->
                card.entries.forEach { actions.onCardSeen(it.broadcastId) }
            else -> actions.onCardSeen(card.cardId)
        }
    }

    val prevCardLabel = stringResource(R.string.broadcasts_prev_card_a11y)
    val nextCardLabel = stringResource(R.string.broadcasts_next_card_a11y)

    Box(
        modifier =
            modifier.fillMaxSize().semantics {
                if (cards.size > 1) {
                    val a11yActions = ArrayList<CustomAccessibilityAction>(2)
                    if (pagerState.currentPage > 0) {
                        a11yActions.add(
                            CustomAccessibilityAction(prevCardLabel) {
                                scope.launch {
                                    val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                                    if (motionEnabled) pagerState.animateScrollToPage(target)
                                    else pagerState.scrollToPage(target)
                                }
                                true
                            }
                        )
                    }
                    if (pagerState.currentPage < cards.lastIndex) {
                        a11yActions.add(
                            CustomAccessibilityAction(nextCardLabel) {
                                scope.launch {
                                    val target =
                                        (pagerState.currentPage + 1).coerceAtMost(cards.lastIndex)
                                    if (motionEnabled) pagerState.animateScrollToPage(target)
                                    else pagerState.scrollToPage(target)
                                }
                                true
                            }
                        )
                    }
                    customActions = a11yActions
                }
            }
    ) {
        Floor1OpenSpatialSkyCanvas(skyWash = skyWash, modifier = Modifier.fillMaxSize())

        Column(modifier = Modifier.fillMaxSize().padding(vertical = 14.dp)) {
            Floor1MinimalHeaderBar(
                currentIndex = if (cards.isEmpty()) 0 else pagerState.currentPage + 1,
                totalCards = cards.size,
                onReturnToHorizon = {
                    VipiHaptics.selectionTick(view)
                    actions.onReturnToHorizon()
                },
                onToggleComposer = {
                    VipiHaptics.selectionTick(view)
                    composerOpen = !composerOpen
                },
            )

            AnimatedVisibility(
                visible = composerOpen,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                BroadcastComposerCard(
                    activeRitualWindow = state.deck.activeRitualWindow,
                    onPublishStatusNote = { text, emoji ->
                        actions.onPublishStatusNote(text, emoji)
                        composerOpen = false
                    },
                    onPublishVoicePostcard = { dur, wave ->
                        actions.onPublishVoicePostcard(dur, wave)
                        composerOpen = false
                    },
                    onPublishRitual = { kind, scene, note ->
                        actions.onPublishRitual(kind, scene, note)
                        composerOpen = false
                    },
                    onDismiss = { composerOpen = false },
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }

            if (cards.isEmpty()) {
                Floor1CalmEmptySkyState(
                    onOpenComposer = { composerOpen = true },
                    modifier = Modifier.weight(1f).padding(horizontal = 32.dp),
                )
            } else {
                Floor1EditorialHairlineRail(
                    totalCards = cards.size,
                    activeIndex = pagerState.currentPage,
                    onSelectPage = { idx ->
                        VipiHaptics.selectionTick(view)
                        scope.launch {
                            if (motionEnabled) {
                                pagerState.animateScrollToPage(
                                    idx,
                                    animationSpec = VipiMotion.Smooth,
                                )
                            } else {
                                pagerState.scrollToPage(idx)
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
                HorizontalPager(
                    state = pagerState,
                    contentPadding = PaddingValues(horizontal = 32.dp),
                    pageSpacing = 18.dp,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { pageIndex ->
                    val pageOffset =
                        ((pagerState.currentPage - pageIndex) +
                                pagerState.currentPageOffsetFraction)
                            .absoluteValue
                            .coerceIn(0f, 1f)
                    val spatialScale = if (motionEnabled) 1f - (0.04f * pageOffset) else 1f
                    val spatialAlpha = 1f - (0.16f * pageOffset)
                    val spatialLiftPx = if (motionEnabled) 14f * pageOffset else 0f

                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    scaleX = spatialScale
                                    scaleY = spatialScale
                                    alpha = spatialAlpha
                                    translationY = spatialLiftPx
                                }
                                .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Floor1DeckCardHost(
                            card = cards[pageIndex],
                            state = state,
                            actions = actions,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Floor1OpenSpatialSkyCanvas(
    skyWash: HorizonSkyWash,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawRect(
            brush =
                Brush.verticalGradient(
                    colors =
                        listOf(
                            Color(skyWash.zenithArgb),
                            Color(skyWash.upperMidArgb),
                            Color(skyWash.lowerMidArgb),
                            Color(skyWash.horizonGlowArgb),
                        )
                ),
            size = size,
        )
        drawCircle(
            color = Color(skyWash.lampHaloArgb).copy(alpha = 0.22f),
            radius = size.minDimension * 0.42f,
            center = Offset(size.width * 0.78f, size.height * 0.18f),
        )
        val lowerHorizonRidge =
            Path().apply {
                moveTo(0f, size.height * 0.91f)
                quadraticTo(
                    size.width * 0.34f,
                    size.height * 0.85f,
                    size.width * 0.68f,
                    size.height * 0.90f,
                )
                quadraticTo(
                    size.width * 0.86f,
                    size.height * 0.93f,
                    size.width,
                    size.height * 0.88f,
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
        drawPath(
            path = lowerHorizonRidge,
            color = Color(skyWash.distantHillArgb).copy(alpha = 0.24f),
        )
    }
}

@Composable
private fun Floor1DeckCardHost(
    card: BroadcastDeckCard,
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
) {
    when (card) {
        is BroadcastDeckCard.MomentCard ->
            CircleMomentEditorialCard(
                card = card,
                selfUserId = state.selfUserId,
                nowMs = state.nowMs,
                onSendPrivateReply = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.VoicePostcardCard ->
            VoicePostcardEditorialCard(
                card = card,
                isPlaying = state.playingVoiceBroadcastId == card.cardId,
                selfUserId = state.selfUserId,
                nowMs = state.nowMs,
                onTogglePlayback = actions.onToggleVoicePlayback,
                onSendPrivateReply = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.StatusNoteCard ->
            StatusNoteEditorialCard(
                card = card,
                selfUserId = state.selfUserId,
                nowMs = state.nowMs,
                onSendPrivateReply = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.RitualClusterCard ->
            DailyRitualClusterCard(
                cluster = card,
                keepsakeLedger = state.keepsakeLedger,
                onReciprocateRitual = actions.onReciprocateRitual,
                onReplyPrivately = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.SundayDigestCard -> SundayDigestEditorialCard(card = card)
    }
}

@Composable
private fun Floor1MinimalHeaderBar(
    currentIndex: Int,
    totalCards: Int,
    onReturnToHorizon: () -> Unit,
    onToggleComposer: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier =
                Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .semantics { role = Role.Button }
                    .clickable(onClick = onReturnToHorizon)
                    .padding(horizontal = 4.dp),
        ) {
            Text(
                text = "↓ " + stringResource(R.string.broadcasts_return_horizon),
                color = palette.ink,
                fontSize = 14.sp,
            )
        }
        if (totalCards > 0) {
            Text(
                text = "$currentIndex / $totalCards",
                color = palette.secondary,
                fontSize = 13.sp,
            )
        }
        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier =
                Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .semantics { role = Role.Button }
                    .clickable(onClick = onToggleComposer)
                    .padding(horizontal = 4.dp),
        ) {
            Text(
                text = "+ " + stringResource(R.string.broadcasts_compose_action),
                color = palette.action,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun Floor1EditorialHairlineRail(
    totalCards: Int,
    activeIndex: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val capped = totalCards.coerceAtMost(24)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until capped) {
            val isActive = i == activeIndex
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.weight(if (isActive) 2.6f else 1f)
                        .height(44.dp)
                        .semantics { role = Role.Button }
                        .clickable { onSelectPage(i) },
            ) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) palette.action else palette.ink.copy(alpha = 0.16f)
                            )
                )
            }
        }
    }
}

@Composable
private fun Floor1CalmEmptySkyState(
    onOpenComposer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.broadcasts_empty_title),
                color = palette.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable(onClick = onOpenComposer)
                        .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_compose_action),
                    color = palette.action,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
