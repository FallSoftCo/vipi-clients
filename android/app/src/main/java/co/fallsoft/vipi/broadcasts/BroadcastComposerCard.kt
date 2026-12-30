package co.fallsoft.vipi.broadcasts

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R

/** Composer tab modes inside Floor `+1` Broadcasts (Daily Rituals live diegetically on Horizon). */
enum class BroadcastComposerTab {
    STATUS_NOTE,
    VOICE_POSTCARD,
}

/**
 * Clean media-agnostic bridge injected from `SpatialShellStages` (`app` layer) so `broadcasts`
 * records real `MicCapture` audio, computes real SHA-256, and uploads encrypted blobs without
 * introducing a `broadcasts -> media` DAG back-edge.
 */
internal data class VoicePostcardRecorderHooks(
    val isRecording: Boolean = false,
    val isPublishing: Boolean = false,
    val elapsedMs: Long = 0L,
    val waveformSamples: List<Int> = emptyList(),
    val hasRecordedClip: Boolean = false,
    val errorMessage: String? = null,
    val publishSuccessCount: Int = 0,
    val onStartRecording: () -> Unit = {},
    val onStopRecording: () -> Unit = {},
    val onDiscardRecording: () -> Unit = {},
    val onPublishRecording: () -> Unit = {},
    val onClearError: () -> Unit = {},
)

/**
 * Playful, warm postcard composer sheet floating over the full-screen Living Horizon when `+ Post`
 * is tapped in the bottom toolbar (60-grapheme Serif Postcard Notes & tactile Voice Postcards).
 */
@Composable
internal fun BroadcastComposerCard(
    onPublishStatusNote: (String, String?) -> Unit,
    onPublishVoicePostcard: (Long, List<Int>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    voiceRecorderHooks: VoicePostcardRecorderHooks? = null,
) {
    var selectedTab by remember { mutableStateOf(BroadcastComposerTab.STATUS_NOTE) }
    val initialPublishCount = remember { voiceRecorderHooks?.publishSuccessCount ?: 0 }
    LaunchedEffect(voiceRecorderHooks?.publishSuccessCount) {
        val current = voiceRecorderHooks?.publishSuccessCount ?: 0
        if (current > initialPublishCount) {
            onDismiss()
        }
    }
    SkeuomorphicPostcardSurface(
        seedKey = "broadcast-composer",
        showCorrespondenceRules = true,
        modifier = modifier,
    ) { stationery ->
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComposerModePill(
                        label = stringResource(R.string.broadcasts_postcard_note_tab),
                        selected = selectedTab == BroadcastComposerTab.STATUS_NOTE,
                        stationery = stationery,
                        onClick = { selectedTab = BroadcastComposerTab.STATUS_NOTE },
                    )
                    ComposerModePill(
                        label = stringResource(R.string.broadcasts_kind_voice),
                        selected = selectedTab == BroadcastComposerTab.VOICE_POSTCARD,
                        stationery = stationery,
                        onClick = { selectedTab = BroadcastComposerTab.VOICE_POSTCARD },
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .semantics { role = Role.Button }
                            .clickable(onClick = onDismiss),
                ) {
                    Text(text = "×", color = stationery.secondaryInk, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            when (selectedTab) {
                BroadcastComposerTab.STATUS_NOTE ->
                    StatusNoteComposerPane(stationery = stationery, onPublish = onPublishStatusNote)
                BroadcastComposerTab.VOICE_POSTCARD ->
                    VoicePostcardRecorderPane(
                        stationery = stationery,
                        hooks = voiceRecorderHooks,
                        onFallbackPublish = onPublishVoicePostcard,
                    )
            }
        }
    }
}

@Composable
private fun ComposerModePill(
    label: String,
    selected: Boolean,
    stationery: PostcardStationeryPalette,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) stationery.stampHaloFill else Color.Transparent)
                .border(
                    width = if (selected) 1.dp else 0.75.dp,
                    color =
                        if (selected) stationery.accent.copy(alpha = 0.78f)
                        else stationery.borderOuter.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(2.dp),
                )
                .semantics { role = Role.Tab }
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) stationery.ink else stationery.secondaryInk,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/**
 * Preserves spaces while typing; delegates to core `BroadcastsInnerCodec.truncateStatusNoteDraft`.
 */
internal fun sanitizeStatusNoteDraftInput(raw: String): String =
    BroadcastsInnerCodec.truncateStatusNoteDraft(raw)

@Composable
private fun StatusNoteComposerPane(
    stationery: PostcardStationeryPalette,
    onPublish: (String, String?) -> Unit,
) {
    var noteDraft by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf<String?>("☕") }
    val count = BroadcastGraphemes.count(noteDraft)
    val emojis = listOf("☕", "🌿", "🍜", "🌙", "📖")
    val placeholderText = stringResource(R.string.broadcasts_status_placeholder)

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (emoji in emojis) {
                val active = selectedEmoji == emoji
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(40.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (active) stationery.stampHaloFill else Color.Transparent)
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color =
                                    if (active) stationery.accent.copy(alpha = 0.70f)
                                    else Color.Transparent,
                                shape = RoundedCornerShape(2.dp),
                            )
                            .clickable { selectedEmoji = if (active) null else emoji },
                ) {
                    Text(text = emoji, fontSize = 18.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = noteDraft,
            onValueChange = { raw -> noteDraft = sanitizeStatusNoteDraftInput(raw) },
            textStyle =
                TextStyle(
                    color = stationery.ink,
                    fontFamily = FontFamily.Serif,
                    fontSize = 19.sp,
                    lineHeight = 26.sp,
                ),
            cursorBrush = SolidColor(stationery.accent),
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (noteDraft.isEmpty()) {
                        Text(
                            text = placeholderText,
                            color = stationery.secondaryInk,
                            fontFamily = FontFamily.Serif,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            fontSize = 17.sp,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Box(
            Modifier.fillMaxWidth()
                .height(0.85.dp)
                .background(stationery.postmarkInk.copy(alpha = 0.45f))
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    stringResource(
                        R.string.broadcasts_status_counter,
                        count,
                        BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES,
                    ),
                color = stationery.secondaryInk,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
            val valid = BroadcastsInnerCodec.validateStatusNote(noteDraft, selectedEmoji)
            val canSend = valid is BroadcastCodecResult.Ok
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (canSend) stationery.accent
                            else stationery.accent.copy(alpha = 0.36f)
                        )
                        .semantics { role = Role.Button }
                        .clickable(enabled = canSend) {
                            onPublish(
                                BroadcastsInnerCodec.truncateStatusNote(noteDraft),
                                selectedEmoji,
                            )
                            noteDraft = ""
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_status_publish_cta),
                    color = stationery.onAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun VoicePostcardRecorderPane(
    stationery: PostcardStationeryPalette,
    hooks: VoicePostcardRecorderHooks?,
    onFallbackPublish: (Long, List<Int>) -> Unit,
) {
    val active = hooks ?: VoicePostcardRecorderHooks()
    val durationSec = ((active.elapsedMs + 500L) / 1_000L).coerceAtLeast(0L).toInt()
    val displayBars =
        if (active.waveformSamples.isNotEmpty()) active.waveformSamples else List(16) { 18 }
    val statusLabel =
        when {
            active.isPublishing -> "Encrypting & sending…"
            active.isRecording -> "REC 0:%02d".format(durationSec.coerceAtMost(60))
            active.hasRecordedClip -> "Ready · 0:%02d".format(durationSec.coerceIn(1, 60))
            else -> "Tap Record to capture a voice postcard"
        }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        VoiceWaveformBars(
            samples = displayBars,
            activeFraction =
                when {
                    active.isRecording -> 1f
                    active.hasRecordedClip -> 1f
                    else -> 0.12f
                },
            activeColor = stationery.accent,
            inactiveColor = stationery.secondaryInk.copy(alpha = 0.34f),
            modifier = Modifier.fillMaxWidth().height(40.dp),
        )
        Text(
            text = active.errorMessage ?: statusLabel,
            color =
                if (active.errorMessage != null) Color(0xFFB3261EL) else stationery.secondaryInk,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active.isRecording) stationery.stampHaloFill
                                else Color.Transparent
                            )
                            .border(
                                1.dp,
                                if (active.isRecording) stationery.accent
                                else stationery.borderOuter.copy(alpha = 0.65f),
                                RoundedCornerShape(2.dp),
                            )
                            .semantics { role = Role.Button }
                            .clickable(enabled = !active.isPublishing) {
                                if (active.isRecording) active.onStopRecording()
                                else active.onStartRecording()
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text =
                            stringResource(
                                if (active.isRecording) R.string.broadcasts_voice_record_stop
                                else R.string.broadcasts_voice_record_start
                            ),
                        color = stationery.ink,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
                if (active.hasRecordedClip && !active.isRecording && !active.isPublishing) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .border(
                                    0.8.dp,
                                    stationery.borderOuter.copy(alpha = 0.55f),
                                    RoundedCornerShape(2.dp),
                                )
                                .semantics { role = Role.Button }
                                .clickable { active.onDiscardRecording() }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Clear",
                            color = stationery.secondaryInk,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            val ready = !active.isRecording && !active.isPublishing && active.hasRecordedClip
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (ready) stationery.accent else stationery.accent.copy(alpha = 0.36f)
                        )
                        .semantics { role = Role.Button }
                        .clickable(enabled = ready) {
                            if (hooks != null) {
                                hooks.onPublishRecording()
                            } else {
                                onFallbackPublish(
                                    active.elapsedMs.coerceAtLeast(1_000L),
                                    displayBars,
                                )
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_voice_publish_cta),
                    color = stationery.onAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
