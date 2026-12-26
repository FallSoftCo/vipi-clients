package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale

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

/** Minimal postcard header: monogram, friend name, and plain quiet expiry (zero eyebrows/pills). */
@Composable
private fun BroadcastPostcardHeader(
    record: DecryptedBroadcastRecord,
    nowMs: Long,
) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(34.dp)
                        .clip(CircleShape)
                        .background(
                            palette.avatars[record.authenticatedSenderId.hashCode().and(3)]
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = record.senderDisplayName.take(1).uppercase(Locale.ROOT),
                    color = palette.avatarInk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
            Text(
                text = record.senderDisplayName,
                color = palette.ink,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = remainingExpiryLabel(record.envelope.expiresAtMs, nowMs),
            color = palette.secondary,
            fontSize = 12.sp,
        )
    }
}

/** Single hairline private 1:1 reply footer directly on the postcard (zero boxes or pill soup). */
@Composable
internal fun BroadcastPrivateDmReplyLine(
    broadcastId: String,
    isSelfCard: Boolean,
    onSendPrivateReply: (String, String) -> Unit,
) {
    if (isSelfCard) return
    val palette = vipiPalette()
    val view = LocalView.current
    var draft by remember(broadcastId) { mutableStateOf("") }
    val defaultQuickReply = stringResource(R.string.broadcasts_quick_reply_warm)
    val placeholderText = stringResource(R.string.broadcasts_reply_placeholder)

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.separator))
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = BroadcastGraphemes.truncate(it, 280) },
                singleLine = true,
                textStyle = TextStyle(color = palette.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(palette.action),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) {
                            Text(
                                text = placeholderText,
                                color = palette.secondary,
                                fontSize = 14.sp,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            val clean = BroadcastGraphemes.sanitizeSingleLine(draft)
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable {
                            VipiHaptics.sendCommit(view)
                            onSendPrivateReply(
                                broadcastId,
                                clean.ifEmpty { defaultQuickReply },
                            )
                            draft = ""
                        }
                        .padding(start = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_reply_send_cta),
                    color = palette.action,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

/** Single-layer 24h Circle Moment postcard with 1-tap private 1:1 DM reply. */
@Composable
internal fun CircleMomentEditorialCard(
    card: BroadcastDeckCard.MomentCard,
    selfUserId: String,
    nowMs: Long,
    onSendPrivateReply: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.incomingOutline),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            BroadcastPostcardHeader(record = card.record, nowMs = nowMs)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(236.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                colors =
                                    listOf(
                                        palette.outgoing.copy(alpha = 0.42f),
                                        palette.practiceFill.copy(alpha = 0.32f),
                                        palette.incoming,
                                    )
                            )
                        )
            )
            val caption = card.moment.caption
            if (!caption.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = caption,
                    color = palette.ink,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                )
            }
            Spacer(Modifier.height(16.dp))
            BroadcastPrivateDmReplyLine(
                broadcastId = card.cardId,
                isSelfCard = card.record.authenticatedSenderId == selfUserId,
                onSendPrivateReply = onSendPrivateReply,
            )
        }
    }
}

/**
 * Single-layer Voice Postcard (`<= 60s`) directly on warm card stock (zero nested waveform box).
 */
@Composable
internal fun VoicePostcardEditorialCard(
    card: BroadcastDeckCard.VoicePostcardCard,
    isPlaying: Boolean,
    selfUserId: String,
    nowMs: Long,
    onTogglePlayback: (String) -> Unit,
    onSendPrivateReply: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val durationSec = ((card.postcard.durationMs + 500L) / 1000L).coerceAtLeast(1L).toInt()
    val playA11y =
        stringResource(
            if (isPlaying) R.string.broadcasts_voice_pause else R.string.broadcasts_voice_play
        )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.incomingOutline),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            BroadcastPostcardHeader(record = card.record, nowMs = nowMs)
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(palette.action)
                            .semantics {
                                role = Role.Button
                                contentDescription = playA11y
                            }
                            .clickable { onTogglePlayback(card.cardId) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isPlaying) "❚❚" else "▶",
                        color = palette.onAction,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }
                VoiceWaveformBars(
                    samples = card.postcard.waveformSamples,
                    activeFraction = if (isPlaying) 0.55f else 0f,
                    modifier = Modifier.weight(1f).height(40.dp),
                )
                Text(
                    text = "${durationSec}s",
                    color = palette.secondary,
                    fontSize = 12.sp,
                )
            }
            val transcript = card.postcard.transcriptHint
            if (!transcript.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = transcript,
                    color = palette.secondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
            Spacer(Modifier.height(18.dp))
            BroadcastPrivateDmReplyLine(
                broadcastId = card.cardId,
                isSelfCard = card.record.authenticatedSenderId == selfUserId,
                onSendPrivateReply = onSendPrivateReply,
            )
        }
    }
}

@Composable
internal fun VoiceWaveformBars(
    samples: List<Int>,
    activeFraction: Float,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Canvas(modifier = modifier) {
        if (samples.isEmpty()) return@Canvas
        val count = samples.size.coerceAtMost(BroadcastsPolicy.MAX_VOICE_WAVEFORM_SAMPLES)
        val step = size.width / count.toFloat()
        val barWidth = (step * 0.56f).coerceAtLeast(2.5f)
        for (i in 0 until count) {
            val norm = (samples[i].coerceIn(8, 100) / 100f)
            val barH = (size.height * norm).coerceAtLeast(4f)
            val filled = (i.toFloat() / count.toFloat()) <= activeFraction
            drawRoundRect(
                color = if (filled) palette.action else palette.outline.copy(alpha = 0.6f),
                topLeft = Offset(i * step, (size.height - barH) * 0.5f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth * 0.5f, barWidth * 0.5f),
            )
        }
    }
}

/**
 * Single-layer 60-grapheme-cluster Status Note postcard (typography sits directly on card stock).
 */
@Composable
internal fun StatusNoteEditorialCard(
    card: BroadcastDeckCard.StatusNoteCard,
    selfUserId: String,
    nowMs: Long,
    onSendPrivateReply: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.incomingOutline),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            BroadcastPostcardHeader(record = card.record, nowMs = nowMs)
            Spacer(Modifier.height(20.dp))
            val emoji = card.statusNote.moodEmoji
            if (!emoji.isNullOrBlank()) {
                Text(text = emoji, fontSize = 26.sp)
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = card.statusNote.text,
                color = palette.ink,
                fontSize = 23.sp,
                lineHeight = 31.sp,
            )
            Spacer(Modifier.height(22.dp))
            BroadcastPrivateDmReplyLine(
                broadcastId = card.cardId,
                isSelfCard = card.record.authenticatedSenderId == selfUserId,
                onSendPrivateReply = onSendPrivateReply,
            )
        }
    }
}

/** Single-layer Sunday Digest postcard (date, summary prose, and inline friend names). */
@Composable
internal fun SundayDigestEditorialCard(
    card: BroadcastDeckCard.SundayDigestCard,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.incomingOutline),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Text(
                text =
                    stringResource(
                        R.string.broadcasts_digest_week_of,
                        card.digest.weekStartIsoDate,
                    ),
                color = palette.secondary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = card.digest.summaryLine,
                color = palette.ink,
                fontSize = 20.sp,
                lineHeight = 28.sp,
            )
            if (card.digest.friendDisplayNames.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(palette.separator))
                Spacer(Modifier.height(14.dp))
                Text(
                    text = card.digest.friendDisplayNames.joinToString(" · "),
                    color = palette.secondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
