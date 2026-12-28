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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
 * Playful, warm postcard composer sheet floating over the full-screen Living Horizon when `+ Post`
 * is tapped in the bottom toolbar (60-grapheme Serif Postcard Notes & tactile Voice Postcards).
 */
@Composable
internal fun BroadcastComposerCard(
    onPublishStatusNote: (String, String?) -> Unit,
    onPublishVoicePostcard: (Long, List<Int>) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableStateOf(BroadcastComposerTab.STATUS_NOTE) }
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
                        VoicePostcardRecorderPane(onPublish = onPublishVoicePostcard)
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
private fun VoicePostcardRecorderPane(onPublish: (Long, List<Int>) -> Unit) {
    var isRecording by remember { mutableStateOf(false) }
    var recordedDurationSec by remember { mutableIntStateOf(0) }
    val previewWaveform = remember {
        listOf(22, 46, 68, 54, 82, 74, 38, 62, 88, 64, 42, 76, 58, 35, 66, 48)
    }

    Column {
        VoiceWaveformBars(
            samples = previewWaveform,
            activeFraction = if (isRecording || recordedDurationSec > 0) 1f else 0.25f,
            modifier = Modifier.fillMaxWidth().height(40.dp),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFF4EDE4L))
                        .semantics { role = Role.Button }
                        .clickable {
                            if (!isRecording) {
                                isRecording = true
                                recordedDurationSec = 12
                            } else {
                                isRecording = false
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text =
                        stringResource(
                            if (isRecording) R.string.broadcasts_voice_record_stop
                            else R.string.broadcasts_voice_record_start
                        ),
                    color = COMPOSER_INK,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
            val ready = !isRecording && recordedDurationSec in 1..60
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
                            onPublish(recordedDurationSec * 1_000L, previewWaveform)
                            recordedDurationSec = 0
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
