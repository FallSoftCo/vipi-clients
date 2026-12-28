package co.fallsoft.vipi.immersion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import kotlinx.coroutines.delay

/** Names match the actual native message actions, independent of touch grammar. */
@Composable
internal fun fullMessageActionDescription(
    showingMeaning: Boolean = false,
    nativeScript: Boolean = false,
    canSwitchScript: Boolean = false,
    mode: ImmersionMode = ImmersionMode.NEW_WORD,
): String = buildList {
    add(
        stringResource(
            if (mode == ImmersionMode.FULL_MESSAGES) R.string.lookup_play_message
            else R.string.full_translation_play
        )
    )
    add(
        stringResource(
            if (showingMeaning) {
                if (mode == ImmersionMode.FULL_MESSAGES) R.string.full_message_show_translation
                else R.string.full_translation_practice
            } else R.string.full_translation_meaning
        )
    )
    if (canSwitchScript)
        add(
            stringResource(
                if (nativeScript) R.string.full_translation_reading
                else R.string.full_translation_script
            )
        )
}
    .joinToString(". ")

/** A visit that has shown a hint never counts toward independent learning. */
@Composable
internal fun FullMessageGestureCue(
    gestures: FullMessageGestures,
    education: HoldEducation?,
    composing: Boolean,
    deferred: Boolean,
    foreground: Boolean,
    onVisibilityChanged: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density) > 0
    val day = java.time.LocalDate.now()
    var observedReveals by remember(gestures) { mutableIntStateOf(gestures.reveals) }
    var independentlyRevealed by remember(gestures) { mutableStateOf(false) }
    var promptedThisVisit by remember(gestures) { mutableStateOf(false) }
    var visible by remember(gestures) { mutableStateOf(false) }
    var reserved by remember(gestures) { mutableStateOf(false) }
    var cueHeight by remember(gestures) { mutableStateOf(0.dp) }
    val eligible =
        education != null &&
            gestures.hasVisibleTranslation &&
            foreground &&
            !deferred &&
            !keyboard &&
            !composing
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(gestures, eligible, day, gestures.reveals, gestures.meaning) {
        val revealed = gestures.reveals != observedReveals
        observedReveals = gestures.reveals
        if (!eligible) {
            visible = false
            reserved = false
            return@LaunchedEffect
        }
        if (revealed) {
            visible = false
            if (!promptedThisVisit && !independentlyRevealed) {
                independentlyRevealed = true
                education.independentReveal(day)
            }
        } else if (!gestures.meaning && !promptedThisVisit && !independentlyRevealed) {
            if (education.hasPreviousImpression()) delay(4_000)
            if (education.claim(day)) {
                promptedThisVisit = true
                reserved = true
                visible = true
            }
        }
    }
    LaunchedEffect(visible, gestures.held) {
        if (!visible && !gestures.held) reserved = false
    }
    LaunchedEffect(visible) {
        if (visible) {
            delay(
                accessibility?.calculateRecommendedTimeoutMillis(
                    8_000,
                    containsText = true,
                    containsControls = true,
                ) ?: 8_000
            )
            visible = false
        }
    }
    LaunchedEffect(visible, eligible) {
        onVisibilityChanged(visible && eligible)
    }
    if (reserved && eligible && (visible || gestures.held)) {
        // Keep the row's footprint while a held message changes face.
        if (visible)
            Box(Modifier.onSizeChanged { cueHeight = with(density) { it.height.toDp() } }) {
                HoldHintRow(gestures) {
                    education.dismiss()
                    visible = false
                    reserved = false
                }
            }
        else androidx.compose.foundation.layout.Spacer(Modifier.height(cueHeight))
    }
}

@Composable
internal fun HoldHintRow(gestures: FullMessageGestures, dismiss: () -> Unit) {
    val description =
        fullMessageActionDescription(
            gestures.meaning,
            gestures.nativeScript,
            gestures.canSwitchScript,
            gestures.mode,
        )
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.hold_original_hint),
            Modifier.weight(1f).clearAndSetSemantics {
                this[SemanticsProperties.TestTag] = "full-message-gesture-cue"
                this[SemanticsProperties.ContentDescription] = listOf(description)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.material3.TextButton(onClick = dismiss) {
            Text(stringResource(R.string.hold_hint_dismiss))
        }
    }
}

internal object ChatGesturesGuideStore {
    private const val SCOPE = "local"
    private const val KEY = "chat-gestures-guide-v1"

    fun isDismissed(vault: VaultStore?): Boolean {
        if (vault == null) return false
        return runCatching { vault.transaction { vault.get(SCOPE, KEY) != null } }
            .getOrDefault(false)
    }

    fun dismiss(vault: VaultStore?) {
        if (vault == null) return
        runCatching { vault.transaction { vault.put(SCOPE, KEY, byteArrayOf(1)) } }
    }
}

@Composable
internal fun ChatGesturesFloatingBanner(
    dismissed: Boolean,
    composing: Boolean,
    deferred: Boolean,
    onOpenGuide: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (dismissed || composing || deferred || keyboard) return
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp)
                .clickable(onClick = onOpenGuide)
                .padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                .testTag("chat-gestures-banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.TouchApp,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.chat_gestures_banner_short),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                stringResource(R.string.chat_gestures_banner_guide),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                maxLines = 1,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).testTag("chat-gestures-dismiss"),
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.hold_hint_dismiss),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private data class GestureGuideTile(
    val icon: ImageVector,
    val gesture: String,
    val outcome: String,
    val detail: String,
    val tag: String,
)

@Composable
internal fun ChatGesturesGuideDialog(onDismiss: () -> Unit) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MaterialTheme.colorScheme
    val tiles =
        listOf(
            GestureGuideTile(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                gesture = stringResource(R.string.gesture_guide_tile_tap_gesture),
                outcome = stringResource(R.string.gesture_guide_tile_tap_outcome),
                detail = stringResource(R.string.gesture_guide_tile_tap_detail),
                tag = "chat-gestures-card-tap",
            ),
            GestureGuideTile(
                icon = Icons.Rounded.TouchApp,
                gesture = stringResource(R.string.gesture_guide_tile_hold_gesture),
                outcome = stringResource(R.string.gesture_guide_tile_hold_outcome),
                detail = stringResource(R.string.gesture_guide_tile_hold_detail),
                tag = "chat-gestures-card-hold",
            ),
            GestureGuideTile(
                icon = Icons.Rounded.OpenInFull,
                gesture = stringResource(R.string.gesture_guide_tile_pinch_gesture),
                outcome = stringResource(R.string.gesture_guide_tile_pinch_outcome),
                detail = stringResource(R.string.gesture_guide_tile_pinch_detail),
                tag = "chat-gestures-card-pinch",
            ),
            GestureGuideTile(
                icon = Icons.Rounded.AddReaction,
                gesture = stringResource(R.string.gesture_guide_tile_react_gesture),
                outcome = stringResource(R.string.gesture_guide_tile_react_outcome),
                detail =
                    stringResource(
                        if (isRtl) R.string.gesture_guide_tile_react_detail_rtl
                        else R.string.gesture_guide_tile_react_detail_ltr
                    ),
                tag = "chat-gestures-card-react",
            ),
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("chat-gestures-sheet"),
        title = {
            Text(
                stringResource(R.string.gesture_guide_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                tiles.chunked(2).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowTiles.forEach { tile ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surfaceContainerHigh,
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                modifier = Modifier.weight(1f).testTag(tile.tag),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier =
                                            Modifier.size(34.dp)
                                                .background(
                                                    colors.primary.copy(alpha = 0.14f),
                                                    CircleShape,
                                                ),
                                    ) {
                                        Icon(
                                            tile.icon,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Text(
                                        text = tile.gesture,
                                        style =
                                            MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                        color = colors.onSurface,
                                    )
                                    Text(
                                        text = "→ ${tile.outcome}",
                                        style =
                                            MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                        color = colors.primary,
                                    )
                                    Text(
                                        text = tile.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("chat-gestures-got-it"),
            ) {
                Text(stringResource(R.string.got_it))
            }
        },
    )
}
