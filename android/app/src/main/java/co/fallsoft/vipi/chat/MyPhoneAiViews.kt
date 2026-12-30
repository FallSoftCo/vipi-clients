package co.fallsoft.vipi.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.immersion.GrammarOverlayHost
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.VipiLanguage
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.translationLanguages
import co.fallsoft.vipi.mebot.MyPhoneAiAvailability
import co.fallsoft.vipi.mebot.MyPhoneAiCharacterProfile
import co.fallsoft.vipi.mebot.MyPhoneAiPromptPolicy
import co.fallsoft.vipi.mebot.MyPhoneAiStore
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date
import java.util.UUID

internal val MY_PHONE_PEER_UUID: UUID =
    UUID.nameUUIDFromBytes(MyPhoneAiCharacterProfile.PEER_ID.toByteArray(Charsets.UTF_8))

/** Circular character portrait rendering Android's bespoke `tree_frog` companion avatar. */
@Composable
internal fun MyPhoneAiAvatar(size: Dp = 46.dp, modifier: Modifier = Modifier) {
    val palette = vipiPalette()
    val identity = remember { MyPhoneAiCharacterProfile.android.toMirrorIdentity() }
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(palette.surface, CircleShape)
                .border(0.75.dp, palette.separator.copy(alpha = 0.65f), CircleShape)
                .testTag("my-phone-character-avatar"),
        contentAlignment = Alignment.Center,
    ) {
        MirrorAvatarCanvas(
            identity = identity,
            surface = MirrorRenderSurface.HORIZON,
            stageOptions = MirrorAvatarStageOptions(framing = MirrorFraming.PORTRAIT),
            showHybridCornerBadge = false,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Natural inbox row for the local on-device `"My Phone"` chat contact. */
@Composable
internal fun MyPhoneAiInboxRow(
    store: MyPhoneAiStore,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val latest = store.latestMessage
    val preview = latest?.text?.takeIf { it.isNotBlank() } ?: store.availability.inboxSubtitle
    val timeLabel =
        remember(latest?.timestampMs) {
            latest?.timestampMs?.let { ts ->
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
            }
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("inbox-my-phone-row"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MyPhoneAiAvatar(size = 46.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (timeLabel != null) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondary,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = preview,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun MyPhoneAiAvailabilityBanner(store: MyPhoneAiStore) {
    val palette = vipiPalette()
    Surface(
        color = palette.surface.copy(alpha = 0.94f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("my-phone-availability-banner"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = store.availability.setupMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.ink,
            )
            when {
                store.availability.canStartDownload -> {
                    Button(
                        onClick = store::startDownload,
                        modifier = Modifier.testTag("my-phone-download-button"),
                    ) {
                        Text("Download on this phone")
                    }
                }
                store.availability == MyPhoneAiAvailability.DOWNLOADING || store.isDownloading -> {
                    val fraction = store.downloadProgressFraction
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
internal fun MyPhoneAiStatusBanner(notice: String, onDismiss: () -> Unit) {
    val palette = vipiPalette()
    Surface(
        color = palette.surface.copy(alpha = 0.92f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("my-phone-status-banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
internal fun MyPhoneAiEmptyPrompt() {
    val palette = vipiPalette()
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 20.dp)) {
        Column(
            modifier = Modifier.align(Alignment.Center).widthIn(max = 320.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MyPhoneAiAvatar(size = 56.dp)
            Text(
                text = "Chat privately on this phone",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink,
            )
            Text(
                text = "Messages stay right here and never leave your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
            )
        }
    }
}

internal data class MyPhoneAiLanguageDialogState(
    val knownLanguage: String,
    val defaultTargetLanguage: String,
    val overrideLanguage: String?,
    val immersionEnabled: Boolean,
    val mode: ImmersionMode,
    val languages: List<VipiLanguage>,
)

@Composable
internal fun MyPhoneAiLanguageDialog(
    state: MyPhoneAiLanguageDialogState,
    onImmersionEnabledChange: (Boolean) -> Unit,
    onModeChange: (ImmersionMode) -> Unit,
    onSelectOverride: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val selectable =
        remember(state.languages, state.knownLanguage) {
            state.languages.filter { it.code != state.knownLanguage }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("My Phone language") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Immersion mode", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.immersionEnabled,
                        onCheckedChange = onImmersionEnabledChange,
                    )
                }
                if (state.immersionEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onModeChange(ImmersionMode.NEW_WORD) }) {
                            Text(
                                text = "New words",
                                fontWeight =
                                    if (state.mode == ImmersionMode.NEW_WORD) FontWeight.Bold
                                    else FontWeight.Normal,
                            )
                        }
                        TextButton(onClick = { onModeChange(ImmersionMode.FULL_MESSAGES) }) {
                            Text(
                                text = "Full messages",
                                fontWeight =
                                    if (state.mode == ImmersionMode.FULL_MESSAGES) FontWeight.Bold
                                    else FontWeight.Normal,
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    item("default") {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { onSelectOverride(null) }
                                    .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "App default (${languageName(state.defaultTargetLanguage)})",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.overrideLanguage == null) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = palette.action,
                                )
                            }
                        }
                    }
                    items(selectable, key = { it.code }) { language ->
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { onSelectOverride(language.code) }
                                    .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${language.name} · ${language.localName}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.overrideLanguage == language.code) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = palette.action,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

internal data class MyPhoneAiOverlayEnv(
    val store: MyPhoneAiStore,
    val knownLanguage: String,
    val defaultTargetLanguage: String,
    val effectiveTarget: String,
    val immersionEnabled: Boolean,
    val mode: ImmersionMode,
    val showClearConfirm: Boolean,
    val showLanguageDialog: Boolean,
    val fullGrammarTarget: GrammarSheetTarget?,
    val speech: SpeechPlayback,
    val audio: ConversationAutoplay?,
)

internal data class MyPhoneAiOverlayActions(
    val onDismissClear: () -> Unit,
    val onCleared: () -> Unit,
    val onImmersionEnabledChange: (Boolean) -> Unit,
    val onModeChange: (ImmersionMode) -> Unit,
    val onDismissLanguage: () -> Unit,
    val onDismissGrammar: () -> Unit,
)

@Composable
internal fun MyPhoneAiOverlays(env: MyPhoneAiOverlayEnv, actions: MyPhoneAiOverlayActions) {
    if (env.showClearConfirm) {
        AlertDialog(
            onDismissRequest = actions.onDismissClear,
            title = { Text("Clear chat with My Phone?") },
            text = { Text("This removes your saved messages on this phone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        env.speech.stop()
                        actions.onCleared()
                        env.store.clearHistory()
                    }
                ) {
                    Text("Clear chat")
                }
            },
            dismissButton = { TextButton(onClick = actions.onDismissClear) { Text("Cancel") } },
        )
    }

    if (env.showLanguageDialog) {
        MyPhoneAiLanguageDialog(
            state =
                MyPhoneAiLanguageDialogState(
                    knownLanguage = env.knownLanguage,
                    defaultTargetLanguage = env.defaultTargetLanguage,
                    overrideLanguage = env.store.practiceLanguageOverride,
                    immersionEnabled = env.immersionEnabled,
                    mode = env.mode,
                    languages = translationLanguages,
                ),
            onImmersionEnabledChange = actions.onImmersionEnabledChange,
            onModeChange = actions.onModeChange,
            onSelectOverride = { env.store.updatePracticeLanguageOverride(it) },
            onDismiss = actions.onDismissLanguage,
        )
    }

    GrammarOverlayHost(
        target = env.fullGrammarTarget,
        onDismiss = actions.onDismissGrammar,
        conversationSpeech = env.audio?.speech,
        conversationTarget = env.effectiveTarget,
    )
}
