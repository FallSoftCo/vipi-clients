package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiPalette

/** Composer tab modes inside Floor `+1` Broadcasts. */
enum class BroadcastComposerTab {
    STATUS_NOTE,
    VOICE_POSTCARD,
    DAILY_RITUAL,
}

/** Single-layer composer postcard for 60-grapheme Status Notes, Voice Postcards, and Rituals. */
@Composable
internal fun BroadcastComposerCard(
    activeRitualWindow: ActiveRitualWindow,
    onPublishStatusNote: (String, String?) -> Unit,
    onPublishVoicePostcard: (Long, List<Int>) -> Unit,
    onPublishRitual: (GreetingRitualKind, String, String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    var selectedTab by remember { mutableStateOf(BroadcastComposerTab.STATUS_NOTE) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.incomingOutline),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ComposerModeLink(
                        label = stringResource(R.string.broadcasts_kind_status),
                        selected = selectedTab == BroadcastComposerTab.STATUS_NOTE,
                        onClick = { selectedTab = BroadcastComposerTab.STATUS_NOTE },
                    )
                    ComposerModeLink(
                        label = stringResource(R.string.broadcasts_kind_voice),
                        selected = selectedTab == BroadcastComposerTab.VOICE_POSTCARD,
                        onClick = { selectedTab = BroadcastComposerTab.VOICE_POSTCARD },
                    )
                    ComposerModeLink(
                        label =
                            stringResource(
                                if (
                                    activeRitualWindow.matchingKind == GreetingRitualKind.GOODNIGHT
                                ) {
                                    R.string.broadcasts_ritual_reciprocate_night
                                } else {
                                    R.string.broadcasts_ritual_reciprocate_morning
                                }
                            ),
                        selected = selectedTab == BroadcastComposerTab.DAILY_RITUAL,
                        onClick = { selectedTab = BroadcastComposerTab.DAILY_RITUAL },
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .semantics { role = Role.Button }
                            .clickable(onClick = onDismiss),
                ) {
                    Text(
                        text = "✕",
                        color = palette.secondary,
                        fontSize = 14.sp,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.separator))
            Spacer(Modifier.height(14.dp))
            when (selectedTab) {
                BroadcastComposerTab.STATUS_NOTE ->
                    StatusNoteComposerPane(onPublish = onPublishStatusNote)
                BroadcastComposerTab.VOICE_POSTCARD ->
                    VoicePostcardRecorderPane(onPublish = onPublishVoicePostcard)
                BroadcastComposerTab.DAILY_RITUAL ->
                    DailyRitualComposerPane(
                        activeRitualWindow = activeRitualWindow,
                        onPublish = onPublishRitual,
                    )
            }
        }
    }
}

@Composable
private fun ComposerModeLink(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = vipiPalette()
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                .semantics { role = Role.Tab }
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.action else palette.secondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun StatusNoteComposerPane(onPublish: (String, String?) -> Unit) {
    val palette = vipiPalette()
    var noteDraft by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf<String?>(null) }
    val count = BroadcastGraphemes.count(noteDraft)
    val emojis = listOf("🍵", "🌿", "☕", "🌙", "📖")
    val placeholderText = stringResource(R.string.broadcasts_status_placeholder)

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (emoji in emojis) {
                val active = selectedEmoji == emoji
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .alpha(if (selectedEmoji == null || active) 1f else 0.42f)
                            .clickable { selectedEmoji = if (active) null else emoji },
                ) {
                    Text(text = emoji, fontSize = 19.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = noteDraft,
            onValueChange = { raw -> noteDraft = BroadcastsInnerCodec.truncateStatusNote(raw) },
            textStyle = TextStyle(color = palette.ink, fontSize = 16.sp),
            cursorBrush = SolidColor(palette.action),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (noteDraft.isEmpty()) {
                        Text(
                            text = placeholderText,
                            color = palette.secondary,
                            fontSize = 15.sp,
                        )
                    }
                    innerTextField()
                }
            },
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
                color = palette.secondary,
                fontSize = 12.sp,
            )
            val valid = BroadcastsInnerCodec.validateStatusNote(noteDraft, selectedEmoji)
            val canSend = valid is BroadcastCodecResult.Ok
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable(enabled = canSend) {
                            onPublish(noteDraft, selectedEmoji)
                            noteDraft = ""
                        }
                        .padding(start = 6.dp),
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_status_publish_cta),
                    color = if (canSend) palette.action else palette.secondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun VoicePostcardRecorderPane(onPublish: (Long, List<Int>) -> Unit) {
    val palette = vipiPalette()
    var isRecording by remember { mutableStateOf(false) }
    var recordedDurationSec by remember { mutableIntStateOf(0) }
    val previewWaveform = remember {
        listOf(22, 46, 68, 54, 82, 74, 38, 62, 88, 64, 42, 76, 58, 35, 66, 48)
    }

    Column {
        VoiceWaveformBars(
            samples = previewWaveform,
            activeFraction = if (isRecording || recordedDurationSec > 0) 1f else 0f,
            modifier = Modifier.fillMaxWidth().height(38.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable {
                            if (!isRecording) {
                                isRecording = true
                                recordedDurationSec = 12
                            } else {
                                isRecording = false
                            }
                        },
            ) {
                Text(
                    text =
                        stringResource(
                            if (isRecording) R.string.broadcasts_voice_record_stop
                            else R.string.broadcasts_voice_record_start
                        ),
                    color = palette.ink,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
            }
            val ready = !isRecording && recordedDurationSec in 1..60
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable(enabled = ready) {
                            onPublish(recordedDurationSec * 1_000L, previewWaveform)
                            recordedDurationSec = 0
                        },
            ) {
                Text(
                    text = stringResource(R.string.broadcasts_voice_publish_cta),
                    color = if (ready) palette.action else palette.secondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun DailyRitualComposerPane(
    activeRitualWindow: ActiveRitualWindow,
    onPublish: (GreetingRitualKind, String, String?) -> Unit,
) {
    val palette = vipiPalette()
    val effectiveKind = activeRitualWindow.matchingKind ?: GreetingRitualKind.MORNING
    val scenes =
        remember(effectiveKind) { DailyRitualProceduralCatalog.scenesForKind(effectiveKind) }
    var selectedSceneId by remember(effectiveKind) { mutableStateOf(effectiveKind.defaultSceneId) }
    var note by remember { mutableStateOf("") }
    val placeholderText = stringResource(R.string.broadcasts_status_placeholder)

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (spec in scenes) {
                val active = spec.sceneId == selectedSceneId
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clickable { selectedSceneId = spec.sceneId }
                            .padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = stringResource(spec.titleRes),
                        color = if (active) palette.action else palette.secondary,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        DailyRitualCanvas(
            spec = DailyRitualProceduralCatalog.resolve(selectedSceneId, effectiveKind),
            modifier = Modifier.fillMaxWidth().height(112.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicTextField(
                value = note,
                onValueChange = { note = BroadcastsInnerCodec.truncateStatusNote(it) },
                singleLine = true,
                textStyle = TextStyle(color = palette.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(palette.action),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (note.isEmpty()) {
                            Text(
                                text = placeholderText,
                                color = palette.secondary,
                                fontSize = 13.sp,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { role = Role.Button }
                        .clickable {
                            onPublish(effectiveKind, selectedSceneId, note.ifBlank { null })
                            note = ""
                        }
                        .padding(start = 6.dp),
            ) {
                Text(
                    text =
                        stringResource(
                            if (effectiveKind == GreetingRitualKind.MORNING) {
                                R.string.broadcasts_ritual_reciprocate_morning
                            } else {
                                R.string.broadcasts_ritual_reciprocate_night
                            }
                        ),
                    color = palette.action,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}
