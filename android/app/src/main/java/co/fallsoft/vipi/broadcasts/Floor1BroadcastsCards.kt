package co.fallsoft.vipi.broadcasts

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonTimezonePanorama
import co.fallsoft.vipi.horizon.HorizonTimezoneStop
import co.fallsoft.vipi.ui.VipiHaptics
import java.util.Locale

/** Pure layout, clock-dedup, and sky-polarity policy for Floor `+1` Broadcasts chrome. */
internal object Floor1ChromePolicy {
    private const val STAGE_HEIGHT_FRACTION = 0.45f
    private const val MIN_STAGE_HEIGHT_PT = 260f
    private const val MAX_STAGE_HEIGHT_PT = 440f
    const val TETHER_HEIGHT_PT = 14f
    const val MIN_PILL_CLEARANCE_PT = 6f
    private val CLOCK_SEGMENT_RE = Regex("""^\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?$""")
    private val TRAILING_CLOCK_RE = Regex("""\s+\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?$""")

    /** Strips any embedded `HH:MM` clock suffix so place pills never duplicate the time. */
    fun stripEmbeddedClock(rawLabel: String): String {
        val cleanParts =
            rawLabel
                .split('·', ',')
                .map(String::trim)
                .filter { it.isNotEmpty() && !CLOCK_SEGMENT_RE.matches(it) }
                .map { it.replace(TRAILING_CLOCK_RE, "").trim() }
                .filter(String::isNotEmpty)
        return cleanParts.joinToString(", ").ifBlank { "Horizon" }
    }

    /** Formats strictly ONE local clock value alongside the cleaned place name. */
    fun formatSinglePlaceAndClock(placeLabel: String, minuteOfDay: Int): String {
        val cleanPlace = stripEmbeddedClock(placeLabel)
        val mod = Math.floorMod(minuteOfDay, 1440)
        return String.format(Locale.US, "%s · %02d:%02d", cleanPlace, mod / 60, mod % 60)
    }

    /** Caps the Horizon stage height so focused friend pills stay clear above the speech-tail. */
    fun resolveStageHeightPt(fullHeightPt: Float): Float {
        if (!fullHeightPt.isFinite()) return 340f
        return (fullHeightPt * STAGE_HEIGHT_FRACTION).coerceIn(
            MIN_STAGE_HEIGHT_PT,
            MAX_STAGE_HEIGHT_PT,
        )
    }

    /** Bottom Y coordinate (pt) of the focused friend's name pill on the expanded Horizon. */
    fun computePromenadePillBottomYPt(stageHeightPt: Float): Float {
        val footY = stageHeightPt * 0.85f
        val charH = 68f
        val hitH = charH + 20f
        return (footY - charH - 4f + hitH)
    }

    /** Returns true when status-bar icons must be pure white over dark/dusk/multi-zone skies. */
    fun isDarkHorizonSky(
        darkTheme: Boolean,
        singleSkyZenithArgb: Long,
        singleSkyPhase: HorizonSkyPhase,
        timezoneStops: List<HorizonTimezoneStop>,
        localMinuteOfDay: Int,
    ): Boolean {
        if (darkTheme) return true
        if (timezoneStops.size >= 2) {
            val anchorUtc = localMinuteOfDay - timezoneStops.first().utcOffsetMinutes
            val sampleFracs = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
            var sumLum = 0f
            for (frac in sampleFracs) {
                val sample =
                    HorizonTimezonePanorama.sampleCyclicSkyColumn(frac, anchorUtc, timezoneStops)
                if (sample.nightGlow >= 0.45f) return true
                sumLum += Color(sample.zenithArgb).luminance()
            }
            return (sumLum / sampleFracs.size.toFloat()) < 0.48f
        }
        return singleSkyPhase != HorizonSkyPhase.DAYLIGHT ||
            Color(singleSkyZenithArgb).luminance() < 0.48f
    }
}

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

/**
 * Classic vintage mailed postcard header: small-caps serif `POST CARD` printed masthead over a
 * two-column split divided by a thin vertical sepia rule — sender signature & expiry directly on
 * cotton stationery (zero corporate `"FROM"` micro-label) opposite the perforated stamp & postmark.
 */
@Composable
private fun BroadcastPostcardHeader(
    record: DecryptedBroadcastRecord,
    nowMs: Long,
    avatarSlot: Int,
    placeClockSubtitle: String,
    stationery: PostcardStationeryPalette,
) {
    val expiry = remainingExpiryLabel(record.envelope.expiresAtMs, nowMs)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.weight(1f)
                    .height(0.7.dp)
                    .background(stationery.postmarkInk.copy(alpha = 0.28f))
            )
            Text(
                text = "POST CARD",
                color = stationery.postmarkInk.copy(alpha = 0.80f),
                fontFamily = FontFamily.Serif,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.2.sp,
                modifier = Modifier.testTag("postcard-vintage-masthead"),
            )
            Box(
                Modifier.weight(1f)
                    .height(0.7.dp)
                    .background(stationery.postmarkInk.copy(alpha = 0.28f))
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = record.senderDisplayName,
                    color = stationery.ink,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = expiry,
                    color = stationery.secondaryInk,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier =
                    Modifier.padding(end = 10.dp)
                        .size(width = 0.8.dp, height = 54.dp)
                        .background(stationery.ruleLine.copy(alpha = 0.72f))
                        .testTag("postcard-vertical-divider")
            )
            PostcardStampAndPostmark(
                avatarSlot = avatarSlot,
                placeClockSubtitle = placeClockSubtitle,
                stationery = stationery,
            )
        }
    }
}

/**
 * Paper-printed private 1-to-1 postcard response strip (strictly ZERO grey bordered reaction pills,
 * ZERO rounded reply textbox, and ZERO public aggregate counts):
 * - Frameless ink-stamped / embossed postcard marks (`♥`, `☕`, `🏮`) with a soft warm rubber-stamp
 *   ink halo when pressed onto the cotton stationery.
 * - Classic ruled sepia stationery baseline (`Reply privately…`) with a frameless ink arrow send.
 */
@Composable
internal fun BroadcastPrivateDmReplyLine(
    broadcastId: String,
    peerFirstName: String,
    isSelfCard: Boolean,
    onSendPrivateReply: (String, String) -> Unit,
    stationery: PostcardStationeryPalette = rememberPostcardStationeryPalette(),
) {
    if (isSelfCard) return
    val view = LocalView.current
    var draft by remember(broadcastId) { mutableStateOf("") }
    var reactionState by remember(broadcastId) { mutableStateOf(PostcardPrivateReactionState()) }
    val defaultQuickReply = stringResource(R.string.broadcasts_quick_reply_warm)
    val placeholderText = stringResource(R.string.broadcasts_reply_privately_short)
    val sendCtaA11y = stringResource(R.string.broadcasts_reply_send_cta)

    Row(
        modifier = Modifier.fillMaxWidth().testTag("postcard-private-reply-row"),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.testTag("postcard-private-reactions"),
        ) {
            for (glyph in reactionState.availableGlyphs) {
                val isSelected = reactionState.selectedGlyph == glyph
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(40.dp)
                            .semantics {
                                role = Role.Button
                                selected = isSelected
                                contentDescription = glyph
                            }
                            .clickable {
                                VipiHaptics.sendCommit(view)
                                reactionState = reactionState.toggle(glyph)
                                onSendPrivateReply(broadcastId, glyph)
                            },
                ) {
                    if (isSelected) {
                        Canvas(modifier = Modifier.size(34.dp).rotate(-7f)) {
                            val r = size.minDimension * 0.45f
                            val c = Offset(size.width * 0.5f, size.height * 0.5f)
                            drawCircle(color = stationery.stampHaloFill, radius = r, center = c)
                            drawCircle(
                                color = stationery.accent.copy(alpha = 0.68f),
                                radius = r,
                                center = c,
                                style = Stroke(width = 1.15.dp.toPx()),
                            )
                            drawCircle(
                                color = stationery.accent.copy(alpha = 0.34f),
                                radius = r - 2.8.dp.toPx(),
                                center = c,
                                style = Stroke(width = 0.7.dp.toPx()),
                            )
                        }
                    }
                    Text(
                        text = glyph,
                        fontSize = 15.sp,
                        color =
                            if (isSelected) stationery.accent
                            else stationery.secondaryInk.copy(alpha = 0.80f),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f).testTag("postcard-ruled-reply-line")) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 36.dp),
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = BroadcastGraphemes.truncate(it, 280) },
                    singleLine = true,
                    textStyle =
                        TextStyle(
                            color = stationery.ink,
                            fontFamily = FontFamily.Serif,
                            fontSize = 14.sp,
                        ),
                    cursorBrush = SolidColor(stationery.accent),
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = placeholderText,
                                    color = stationery.secondaryInk.copy(alpha = 0.76f),
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 13.5.sp,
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
                        Modifier.size(width = 36.dp, height = 36.dp)
                            .semantics {
                                role = Role.Button
                                contentDescription = sendCtaA11y
                            }
                            .clickable {
                                VipiHaptics.sendCommit(view)
                                onSendPrivateReply(
                                    broadcastId,
                                    clean.ifEmpty { defaultQuickReply },
                                )
                                draft = ""
                            },
                ) {
                    Text(
                        text = "→",
                        color = stationery.accent,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                }
            }
            Box(
                Modifier.fillMaxWidth()
                    .height(0.95.dp)
                    .background(
                        if (draft.isNotEmpty()) stationery.accent.copy(alpha = 0.72f)
                        else stationery.postmarkInk.copy(alpha = 0.50f)
                    )
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** 24h Circle Moment physical vintage postcard with sharp mounted print & ruled ink reply. */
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
    SkeuomorphicPostcardSurface(
        seedKey = card.cardId,
        showCorrespondenceRules = true,
        modifier = modifier,
    ) { stationery ->
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            BroadcastPostcardHeader(card.record, nowMs, avatarSlot, placeClockSubtitle, stationery)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(0.85.dp).background(stationery.ruleLine))
            Spacer(Modifier.height(10.dp))
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(140.dp)
                        .border(4.dp, stationery.stampPaper, RoundedCornerShape(1.dp))
                        .border(
                            0.75.dp,
                            stationery.borderOuter.copy(alpha = 0.55f),
                            RoundedCornerShape(1.dp),
                        )
                        .padding(4.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFF6D2B8L), Color(0xFFE5A495L), Color(0xFFC87D6EL))
                            )
                        )
            )
            val caption = card.moment.caption
            if (!caption.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = caption,
                    color = stationery.ink,
                    fontFamily = FontFamily.Serif,
                    fontSize = 17.sp,
                    lineHeight = 23.sp,
                )
            }
            Spacer(Modifier.height(10.dp))
            BroadcastPrivateDmReplyLine(
                broadcastId = card.cardId,
                peerFirstName = card.record.senderDisplayName.substringBefore(' '),
                isSelfCard = card.record.authenticatedSenderId == selfUserId,
                onSendPrivateReply = onSendPrivateReply,
                stationery = stationery,
            )
        }
    }
}

/** Voice Postcard (`<= 60s`) printed directly onto sharp cotton cardstock with ink-seal play. */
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
    SkeuomorphicPostcardSurface(
        seedKey = card.cardId,
        showCorrespondenceRules = true,
        modifier = modifier,
    ) { stationery ->
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            BroadcastPostcardHeader(card.record, nowMs, avatarSlot, placeClockSubtitle, stationery)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(0.85.dp).background(stationery.ruleLine))
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().testTag("postcard-inline-voice-player"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(stationery.accent)
                            .semantics {
                                role = Role.Button
                                contentDescription = playA11y
                            }
                            .clickable { onTogglePlayback(card.cardId) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isPlaying) "❚❚" else "▶",
                        color = stationery.onAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
                VoiceWaveformBars(
                    samples = card.postcard.waveformSamples,
                    activeFraction = if (isPlaying) 0.58f else 0.35f,
                    activeColor = stationery.accent,
                    inactiveColor = stationery.secondaryInk.copy(alpha = 0.34f),
                    modifier = Modifier.weight(1f).height(36.dp),
                )
                Text(
                    text = "0:%02d".format(durationSec),
                    color = stationery.secondaryInk,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                )
            }
            val transcript = card.postcard.transcriptHint
            if (!transcript.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "“$transcript”",
                    color = stationery.ink,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 16.5.sp,
                    lineHeight = 23.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            BroadcastPrivateDmReplyLine(
                broadcastId = card.cardId,
                peerFirstName = card.record.senderDisplayName.substringBefore(' '),
                isSelfCard = card.record.authenticatedSenderId == selfUserId,
                onSendPrivateReply = onSendPrivateReply,
                stationery = stationery,
            )
        }
    }
}

@Composable
internal fun VoiceWaveformBars(
    samples: List<Int>,
    activeFraction: Float,
    modifier: Modifier = Modifier,
    activeColor: Color = Color(0xFFB84C38L),
    inactiveColor: Color = Color(0xFFD8C5BDL),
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
                color = if (filled) activeColor else inactiveColor,
                topLeft = Offset(i * step, (size.height - barH) * 0.5f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(1f, 1f),
            )
        }
    }
}

/** 60-grapheme Postcard Note printed directly onto sharp cotton cardstock in expressive Serif. */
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
    SkeuomorphicPostcardSurface(
        seedKey = card.cardId,
        showCorrespondenceRules = true,
        modifier = modifier,
    ) { stationery ->
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            BroadcastPostcardHeader(card.record, nowMs, avatarSlot, placeClockSubtitle, stationery)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(0.85.dp).background(stationery.ruleLine))
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val emoji = card.statusNote.moodEmoji
                if (!emoji.isNullOrBlank()) {
                    Text(
                        text = emoji,
                        fontSize = 20.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = card.statusNote.text,
                    color = stationery.ink,
                    fontFamily = FontFamily.Serif,
                    fontSize = 21.sp,
                    lineHeight = 29.sp,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            BroadcastPrivateDmReplyLine(
                broadcastId = card.cardId,
                peerFirstName = card.record.senderDisplayName.substringBefore(' '),
                isSelfCard = card.record.authenticatedSenderId == selfUserId,
                onSendPrivateReply = onSendPrivateReply,
                stationery = stationery,
            )
        }
    }
}

/** Calm weekly Sunday Digest keepsake postcard printed on sharp cotton cardstock. */
@Composable
internal fun SundayDigestEditorialCard(
    card: BroadcastDeckCard.SundayDigestCard,
    modifier: Modifier = Modifier,
) {
    SkeuomorphicPostcardSurface(
        seedKey = card.cardId,
        showCorrespondenceRules = true,
        modifier = modifier,
    ) { stationery ->
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                text =
                    stringResource(
                        R.string.broadcasts_digest_week_of,
                        card.digest.weekStartIsoDate,
                    ),
                color = stationery.postmarkInk,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(0.85.dp).background(stationery.ruleLine))
            Spacer(Modifier.height(12.dp))
            Text(
                text = card.digest.summaryLine,
                color = stationery.ink,
                fontFamily = FontFamily.Serif,
                fontSize = 20.sp,
                lineHeight = 28.sp,
            )
            if (card.digest.friendDisplayNames.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = card.digest.friendDisplayNames.joinToString(" · "),
                    color = stationery.secondaryInk,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
