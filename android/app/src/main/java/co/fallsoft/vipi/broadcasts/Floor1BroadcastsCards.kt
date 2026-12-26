package co.fallsoft.vipi.broadcasts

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.ui.VipiHaptics

private val ALABASTER_CARD = Color(0xFFFFFCF8L)
private val ESPRESSO_INK = Color(0xFF22151EL)
private val WARM_PLUM_SUB = Color(0xFF5D4652L)
private val TERRACOTTA_ACTION = Color(0xFFC4553FL)

@Composable
internal fun remainingExpiryLabel(expiresAtMs: Long, nowMs: Long): String {
    val remainingMs = (expiresAtMs - nowMs).coerceAtLeast(60_000L)
    val hours = (remainingMs / 3_600_000L).toInt()
    return if (hours >= 1) {
        stringResource(R.string.broadcasts_hours_left, hours)
    } else {
        val mins = (remainingMs / 60_000L).toInt().coerceAtLeast(1)
        stringResource(R.string.broadcasts_minutes_left, mins)
    }
}

private fun solarHeaderTint(minuteOfDay: Int): Color {
    val mod = Math.floorMod(minuteOfDay, 1440)
    return when {
        mod in 300 until 660 -> Color(0xFFFCE8D5L)
        mod in 990 until 1185 -> Color(0xFFFAD7C3L)
        mod >= 1185 || mod < 300 -> Color(0xFFF5DEC4L)
        else -> Color(0xFFF7EFE2L)
    }
}

@Composable
internal fun Floor1TetheredBroadcastCardHost(
    card: BroadcastDeckCard,
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
    avatarSlot: Int,
    placeClockSubtitle: String,
) {
    when (card) {
        is BroadcastDeckCard.MomentCard ->
            CircleMomentEditorialCard(
                card = card,
                selfUserId = state.selfUserId,
                nowMs = state.nowMs,
                minuteOfDay = state.localMinuteOfDay,
                avatarSlot = avatarSlot,
                placeClockSubtitle = placeClockSubtitle,
                onSendPrivateReply = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.VoicePostcardCard ->
            VoicePostcardEditorialCard(
                card = card,
                isPlaying = state.playingVoiceBroadcastId == card.cardId,
                selfUserId = state.selfUserId,
                nowMs = state.nowMs,
                minuteOfDay = state.localMinuteOfDay,
                avatarSlot = avatarSlot,
                placeClockSubtitle = placeClockSubtitle,
                onTogglePlayback = actions.onToggleVoicePlayback,
                onSendPrivateReply = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.StatusNoteCard ->
            StatusNoteEditorialCard(
                card = card,
                selfUserId = state.selfUserId,
                nowMs = state.nowMs,
                minuteOfDay = state.localMinuteOfDay,
                avatarSlot = avatarSlot,
                placeClockSubtitle = placeClockSubtitle,
                onSendPrivateReply = actions.onSendPrivateDmReply,
            )
        is BroadcastDeckCard.SundayDigestCard -> SundayDigestEditorialCard(card = card)
        is BroadcastDeckCard.RitualClusterCard -> Unit
    }
}

/** Contact-anchored header: 44dp live Mirror portrait + bold contact name + neighborhood & time. */
@Composable
private fun BroadcastPostcardHeader(
    record: DecryptedBroadcastRecord,
    nowMs: Long,
    avatarSlot: Int,
    placeClockSubtitle: String,
) {
    val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(avatarSlot)
    val identity =
        remember(ensemble) {
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = ensemble.speciesId,
                parts = ensemble.parts,
            )
        }
    val expiry = remainingExpiryLabel(record.envelope.expiresAtMs, nowMs)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .border(2.dp, TERRACOTTA_ACTION.copy(alpha = 0.72f), CircleShape)
            ) {
                MirrorAvatarCanvas(
                    identity = identity,
                    catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                    surface = MirrorRenderSurface.MIRROR_STUDIO,
                    activeClips = emptyList(),
                    reduceMotion = true,
                    showHybridCornerBadge = false,
                    stageOptions =
                        MirrorAvatarStageOptions(
                            borderless = true,
                            framing = MirrorFraming.PORTRAIT,
                        ),
                    modifier = Modifier.size(44.dp),
                )
            }
            Column {
                Text(
                    text = record.senderDisplayName,
                    color = ESPRESSO_INK,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$placeClockSubtitle · $expiry",
                    color = WARM_PLUM_SUB,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Playful 1-tap reaction pills + Locket-style private 1:1 DM reply capsule (`> 12:1` contrast). */
@Composable
internal fun BroadcastPrivateDmReplyLine(
    broadcastId: String,
    peerFirstName: String,
    isSelfCard: Boolean,
    onSendPrivateReply: (String, String) -> Unit,
) {
    if (isSelfCard) return
    val view = LocalView.current
    var draft by remember(broadcastId) { mutableStateOf("") }
    var activeReaction by remember(broadcastId) { mutableStateOf<String?>(null) }
    val defaultQuickReply = stringResource(R.string.broadcasts_quick_reply_warm)
    val placeholderText = stringResource(R.string.broadcasts_reply_to_peer, peerFirstName)
    val sendCtaA11y = stringResource(R.string.broadcasts_reply_send_cta)
    val reactions = listOf("♥", "☕", "🏮")

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (glyph in reactions) {
                val selected = activeReaction == glyph
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color(0xFFFAD7C3L) else Color(0xFFF4EDE4L))
                            .border(
                                1.dp,
                                if (selected) TERRACOTTA_ACTION
                                else ESPRESSO_INK.copy(alpha = 0.10f),
                                CircleShape,
                            )
                            .semantics { role = Role.Button }
                            .clickable {
                                VipiHaptics.sendCommit(view)
                                activeReaction = glyph
                                onSendPrivateReply(broadcastId, glyph)
                            },
                ) {
                    Text(text = glyph, fontSize = 15.sp, color = ESPRESSO_INK)
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier.weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFF5EEE5L))
                    .border(1.dp, ESPRESSO_INK.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                    .padding(start = 14.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = BroadcastGraphemes.truncate(it, 280) },
                singleLine = true,
                textStyle = TextStyle(color = ESPRESSO_INK, fontSize = 14.sp),
                cursorBrush = SolidColor(TERRACOTTA_ACTION),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) {
                            Text(
                                text = placeholderText,
                                color = WARM_PLUM_SUB,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            val clean = BroadcastGraphemes.sanitizeSingleLine(draft)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(36.dp)
                        .clip(CircleShape)
                        .background(TERRACOTTA_ACTION)
                        .semantics {
                            role = Role.Button
                            contentDescription = sendCtaA11y
                        }
                        .clickable {
                            VipiHaptics.sendCommit(view)
                            onSendPrivateReply(broadcastId, clean.ifEmpty { defaultQuickReply })
                            draft = ""
                        },
            ) {
                Text(
                    text = "↑",
                    color = Color(0xFFFFFCF7L),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun AtmosphericPostcardShell(
    minuteOfDay: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tint = solarHeaderTint(minuteOfDay)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = ALABASTER_CARD,
        border = BorderStroke(1.dp, TERRACOTTA_ACTION.copy(alpha = 0.24f)),
    ) {
        Box(
            modifier =
                Modifier.background(
                    Brush.verticalGradient(
                        0f to tint.copy(alpha = 0.72f),
                        0.34f to ALABASTER_CARD,
                        1f to ALABASTER_CARD,
                    )
                )
        ) {
            Column(modifier = Modifier.padding(20.dp)) { content() }
        }
    }
}

/** 24h Circle Moment postcard over the Horizon with warm serif caption & private 1:1 reply. */
@Composable
internal fun CircleMomentEditorialCard(
    card: BroadcastDeckCard.MomentCard,
    selfUserId: String,
    nowMs: Long,
    minuteOfDay: Int = 1050,
    avatarSlot: Int = 0,
    placeClockSubtitle: String = "Williamsburg · 17:30",
    onSendPrivateReply: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    AtmosphericPostcardShell(minuteOfDay = minuteOfDay, modifier = modifier) {
        BroadcastPostcardHeader(card.record, nowMs, avatarSlot, placeClockSubtitle)
        Spacer(Modifier.height(14.dp))
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(164.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFFAD8C2L), Color(0xFFEFAEA0L), Color(0xFFD98B7CL))
                        )
                    )
        )
        val caption = card.moment.caption
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = caption,
                color = ESPRESSO_INK,
                fontFamily = FontFamily.Serif,
                fontSize = 18.sp,
                lineHeight = 25.sp,
            )
        }
        Spacer(Modifier.height(14.dp))
        BroadcastPrivateDmReplyLine(
            broadcastId = card.cardId,
            peerFirstName = card.record.senderDisplayName.substringBefore(' '),
            isSelfCard = card.record.authenticatedSenderId == selfUserId,
            onSendPrivateReply = onSendPrivateReply,
        )
    }
}

/** Voice Postcard (`<= 60s`) with warm terracotta player, sunset waveform & serif whisper. */
@Composable
internal fun VoicePostcardEditorialCard(
    card: BroadcastDeckCard.VoicePostcardCard,
    isPlaying: Boolean,
    selfUserId: String,
    nowMs: Long,
    minuteOfDay: Int = 1050,
    avatarSlot: Int = 1,
    placeClockSubtitle: String = "Kyoto · 22:15",
    onTogglePlayback: (String) -> Unit,
    onSendPrivateReply: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val durationSec = ((card.postcard.durationMs + 500L) / 1000L).coerceAtLeast(1L).toInt()
    val playA11y =
        stringResource(
            if (isPlaying) R.string.broadcasts_voice_pause else R.string.broadcasts_voice_play
        )
    AtmosphericPostcardShell(minuteOfDay = minuteOfDay, modifier = modifier) {
        BroadcastPostcardHeader(card.record, nowMs, avatarSlot, placeClockSubtitle)
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(46.dp)
                        .clip(CircleShape)
                        .background(TERRACOTTA_ACTION)
                        .semantics {
                            role = Role.Button
                            contentDescription = playA11y
                        }
                        .clickable { onTogglePlayback(card.cardId) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isPlaying) "❚❚" else "▶",
                    color = Color(0xFFFFFCF7L),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
            VoiceWaveformBars(
                samples = card.postcard.waveformSamples,
                activeFraction = if (isPlaying) 0.58f else 0.35f,
                modifier = Modifier.weight(1f).height(38.dp),
            )
            Text(
                text = "0:%02d".format(durationSec),
                color = WARM_PLUM_SUB,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
            )
        }
        val transcript = card.postcard.transcriptHint
        if (!transcript.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "“$transcript”",
                color = ESPRESSO_INK,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 17.sp,
                lineHeight = 24.sp,
            )
        }
        Spacer(Modifier.height(16.dp))
        BroadcastPrivateDmReplyLine(
            broadcastId = card.cardId,
            peerFirstName = card.record.senderDisplayName.substringBefore(' '),
            isSelfCard = card.record.authenticatedSenderId == selfUserId,
            onSendPrivateReply = onSendPrivateReply,
        )
    }
}

@Composable
internal fun VoiceWaveformBars(
    samples: List<Int>,
    activeFraction: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (samples.isEmpty()) return@Canvas
        val count = samples.size.coerceAtMost(BroadcastsPolicy.MAX_VOICE_WAVEFORM_SAMPLES)
        val step = size.width / count.toFloat()
        val barWidth = (step * 0.58f).coerceAtLeast(3f)
        for (i in 0 until count) {
            val norm = (samples[i].coerceIn(10, 100) / 100f)
            val barH = (size.height * norm).coerceAtLeast(5f)
            val filled = (i.toFloat() / count.toFloat()) <= activeFraction
            drawRoundRect(
                color = if (filled) TERRACOTTA_ACTION else Color(0xFFD8C5BDL),
                topLeft = Offset(i * step, (size.height - barH) * 0.5f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth * 0.5f, barWidth * 0.5f),
            )
        }
    }
}

/**
 * 60-grapheme Postcard Note with expressive 22sp editorial Serif typography (`> 13:1` contrast).
 */
@Composable
internal fun StatusNoteEditorialCard(
    card: BroadcastDeckCard.StatusNoteCard,
    selfUserId: String,
    nowMs: Long,
    minuteOfDay: Int = 1050,
    avatarSlot: Int = 2,
    placeClockSubtitle: String = "Park Slope · 18:10",
    onSendPrivateReply: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    AtmosphericPostcardShell(minuteOfDay = minuteOfDay, modifier = modifier) {
        BroadcastPostcardHeader(card.record, nowMs, avatarSlot, placeClockSubtitle)
        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val emoji = card.statusNote.moodEmoji
            if (!emoji.isNullOrBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFAD7C3L).copy(alpha = 0.65f)),
                ) {
                    Text(text = emoji, fontSize = 19.sp)
                }
            }
            Text(
                text = card.statusNote.text,
                color = ESPRESSO_INK,
                fontFamily = FontFamily.Serif,
                fontSize = 22.sp,
                lineHeight = 30.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
        BroadcastPrivateDmReplyLine(
            broadcastId = card.cardId,
            peerFirstName = card.record.senderDisplayName.substringBefore(' '),
            isSelfCard = card.record.authenticatedSenderId == selfUserId,
            onSendPrivateReply = onSendPrivateReply,
        )
    }
}

/** Calm weekly Sunday Digest keepsake postcard over the Horizon. */
@Composable
internal fun SundayDigestEditorialCard(
    card: BroadcastDeckCard.SundayDigestCard,
    modifier: Modifier = Modifier,
) {
    AtmosphericPostcardShell(minuteOfDay = 540, modifier = modifier) {
        Text(
            text = stringResource(R.string.broadcasts_digest_week_of, card.digest.weekStartIsoDate),
            color = WARM_PLUM_SUB,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = card.digest.summaryLine,
            color = ESPRESSO_INK,
            fontFamily = FontFamily.Serif,
            fontSize = 20.sp,
            lineHeight = 28.sp,
        )
        if (card.digest.friendDisplayNames.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = card.digest.friendDisplayNames.joinToString(" · "),
                color = WARM_PLUM_SUB,
                fontSize = 13.sp,
            )
        }
    }
}
