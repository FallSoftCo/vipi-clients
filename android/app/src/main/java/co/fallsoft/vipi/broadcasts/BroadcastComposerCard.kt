package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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

/** Composer tab modes inside Floor `+1` Broadcasts (Daily Rituals live contextually on Floor 0). */
enum class BroadcastComposerTab {
    STATUS_NOTE,
    VOICE_POSTCARD,
}

private val COMPOSER_ALABASTER = Color(0xFFFFFCF8L)
private val COMPOSER_INK = Color(0xFF22151EL)
private val COMPOSER_SUB = Color(0xFF5D4652L)
private val COMPOSER_ACTION = Color(0xFFC4553FL)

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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = COMPOSER_ALABASTER,
        border = BorderStroke(1.dp, COMPOSER_ACTION.copy(alpha = 0.26f)),
    ) {
        Box(
            modifier =
                Modifier.background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFADBC8L).copy(alpha = 0.65f),
                            COMPOSER_ALABASTER,
                            COMPOSER_ALABASTER,
                        )
                    )
                )
        ) {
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
                            onClick = { selectedTab = BroadcastComposerTab.STATUS_NOTE },
                        )
                        ComposerModePill(
                            label = stringResource(R.string.broadcasts_kind_voice),
                            selected = selectedTab == BroadcastComposerTab.VOICE_POSTCARD,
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
                        Text(text = "×", color = COMPOSER_SUB, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                when (selectedTab) {
                    BroadcastComposerTab.STATUS_NOTE ->
                        StatusNoteComposerPane(onPublish = onPublishStatusNote)
                    BroadcastComposerTab.VOICE_POSTCARD ->
                        VoicePostcardRecorderPane(
                            hooks = voiceRecorderHooks,
                            onFallbackPublish = onPublishVoicePostcard,
                        )
                }
            }
        }
    }
}

@Composable
private fun ComposerModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) Color(0xFFFBE3D4L) else Color(0xFFF4ECE2L))
                .border(
                    1.dp,
                    if (selected) COMPOSER_ACTION.copy(alpha = 0.65f) else Color.Transparent,
                    RoundedCornerShape(999.dp),
                )
                .semantics { role = Role.Tab }
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) COMPOSER_INK else COMPOSER_SUB,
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
private fun StatusNoteComposerPane(onPublish: (String, String?) -> Unit) {
    var noteDraft by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf<String?>("☕") }
    val count = BroadcastGraphemes.count(noteDraft)
    val emojis = listOf("☕", "🌿", "🍜", "🌙", "📖")
    val placeholderText = stringResource(R.string.broadcasts_status_placeholder)

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (emoji in emojis) {
                val active = selectedEmoji == emoji
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(if (active) Color(0xFFFAD7C3L) else Color(0xFFF4EDE4L))
                            .border(
                                1.dp,
                                if (active) COMPOSER_ACTION else COMPOSER_INK.copy(alpha = 0.10f),
                                CircleShape,
                            )
                            .clickable { selectedEmoji = if (active) null else emoji },
                ) {
                    Text(text = emoji, fontSize = 18.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        BasicTextField(
            value = noteDraft,
            onValueChange = { raw -> noteDraft = sanitizeStatusNoteDraftInput(raw) },
            textStyle =
                TextStyle(
                    color = COMPOSER_INK,
                    fontFamily = FontFamily.Serif,
                    fontSize = 19.sp,
                    lineHeight = 26.sp,
                ),
            cursorBrush = SolidColor(COMPOSER_ACTION),
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (noteDraft.isEmpty()) {
                        Text(
                            text = placeholderText,
                            color = COMPOSER_SUB,
                            fontFamily = FontFamily.Serif,
                            fontSize = 17.sp,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Spacer(Modifier.height(14.dp))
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
                color = COMPOSER_SUB,
                fontSize = 12.sp,
            )
            val valid = BroadcastsInnerCodec.validateStatusNote(noteDraft, selectedEmoji)
            val canSend = valid is BroadcastCodecResult.Ok
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (canSend) COMPOSER_ACTION else COMPOSER_ACTION.copy(alpha = 0.36f)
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
                    color = Color(0xFFFFFCF7L),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun VoicePostcardRecorderPane(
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
            modifier = Modifier.fillMaxWidth().height(40.dp),
        )
        Text(
            text = active.errorMessage ?: statusLabel,
            color = if (active.errorMessage != null) Color(0xFFB3261EL) else COMPOSER_SUB,
            fontSize = 12.sp,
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
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (active.isRecording) Color(0xFFFAD7C3L) else Color(0xFFF4EDE4L)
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
                        color = COMPOSER_INK,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
                if (active.hasRecordedClip && !active.isRecording && !active.isPublishing) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xFFF4EDE4L))
                                .semantics { role = Role.Button }
                                .clickable { active.onDiscardRecording() }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Clear",
                            color = COMPOSER_SUB,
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
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (ready) COMPOSER_ACTION else COMPOSER_ACTION.copy(alpha = 0.36f)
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
                    color = Color(0xFFFFFCF7L),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
