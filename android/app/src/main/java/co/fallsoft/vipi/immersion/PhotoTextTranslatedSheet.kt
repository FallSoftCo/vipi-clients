package co.fallsoft.vipi.immersion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion

/**
 * Calm reading-order ModalBottomSheet used for dense menus and overflowing documents (`SHEET`
 * presentation mode) so long translated lines never overlap or shrink to illegibility on the photo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoTextTranslatedSheet(
    controller: PhotoTextOverlayController,
    blocks: List<TranslatedOcrBlock>,
    motionEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val view = LocalView.current
    var holdingAllOriginal by remember(controller.attachmentId) { mutableStateOf(false) }
    var holdingRowId by remember(controller.attachmentId) { mutableStateOf<String?>(null) }

    val speakingAll = controller.isSpeakingFullSheet()
    val speakingBlockId = controller.speakingBlockId()
    val anySpeakable = blocks.any { it.isSpeakableInTarget(controller.targetLanguage) }
    val holdOriginalLabel = stringResource(R.string.photo_text_hold_original)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("photo-text-translated-sheet"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.photo_text_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text =
                            if (blocks.size == 1)
                                stringResource(R.string.photo_text_sheet_count_one)
                            else stringResource(R.string.photo_text_sheet_count, blocks.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Hold-to-reveal original text across the sheet
                Surface(
                    shape = CircleShape,
                    color =
                        if (holdingAllOriginal) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border =
                        BorderStroke(
                            1.dp,
                            if (holdingAllOriginal) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    modifier =
                        Modifier.pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        VipiHaptics.immersionRevealHold(view)
                                        holdingAllOriginal = true
                                        try {
                                            tryAwaitRelease()
                                        } finally {
                                            holdingAllOriginal = false
                                        }
                                    }
                                )
                            }
                            .semantics {
                                customActions =
                                    listOf(
                                        CustomAccessibilityAction(holdOriginalLabel) {
                                            holdingAllOriginal = !holdingAllOriginal
                                            true
                                        }
                                    )
                            }
                            .testTag("photo-text-sheet-hold-original"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Visibility,
                            contentDescription = null,
                            tint =
                                if (holdingAllOriginal) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text =
                                stringResource(
                                    if (holdingAllOriginal) R.string.photo_text_original_badge
                                    else R.string.photo_text_hold_original
                                ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color =
                                if (holdingAllOriginal) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                if (anySpeakable) {
                    IconButton(
                        onClick = { controller.onSpeakAll(blocks) },
                        modifier = Modifier.testTag("photo-text-sheet-speak-all"),
                    ) {
                        Icon(
                            imageVector =
                                if (speakingAll) Icons.Outlined.StopCircle
                                else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription =
                                stringResource(
                                    if (speakingAll) R.string.photo_text_stop_speaking
                                    else R.string.photo_text_speak_all
                                ),
                            tint =
                                if (speakingAll) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            LazyColumn(
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(blocks, key = { it.block.id }) { item ->
                    val showOriginal = holdingAllOriginal || holdingRowId == item.block.id
                    val showReading = item.block.id in controller.showReadingIds
                    val isSpeaking = speakingBlockId == item.block.id
                    val canSpeak = item.isSpeakableInTarget(controller.targetLanguage)

                    PhotoTextSheetRow(
                        item = item,
                        targetLanguage = controller.targetLanguage,
                        showOriginal = showOriginal,
                        showReading = showReading,
                        isSpeaking = isSpeaking,
                        canSpeak = canSpeak,
                        motionEnabled = motionEnabled,
                        onHoldStart = {
                            VipiHaptics.immersionRevealHold(view)
                            holdingRowId = item.block.id
                        },
                        onHoldEnd = { if (holdingRowId == item.block.id) holdingRowId = null },
                        onToggleReading = { controller.onToggleReading(item.block.id) },
                        onSpeak = { controller.onSpeakBlock(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoTextSheetRow(
    item: TranslatedOcrBlock,
    targetLanguage: String,
    showOriginal: Boolean,
    showReading: Boolean,
    isSpeaking: Boolean,
    canSpeak: Boolean,
    motionEnabled: Boolean,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
    onToggleReading: () -> Unit,
    onSpeak: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color =
            if (isSpeaking) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surfaceContainerLow,
        border =
            if (isSpeaking) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            else null,
        modifier =
            Modifier.fillMaxWidth()
                .pointerInput(item.block.id) {
                    detectTapGestures(
                        onLongPress = { onHoldStart() },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                onHoldEnd()
                            }
                        },
                    )
                }
                .testTag("photo-text-sheet-item-${item.block.id}"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AnimatedContent(
                    targetState =
                        if (showOriginal) item.block.text else item.displayText(showReading),
                    transitionSpec = {
                        fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)) togetherWith
                            fadeOut(VipiMotion.inkCrossfadeSpec(motionEnabled))
                    },
                    label = "SheetRowText",
                ) { shown ->
                    Text(
                        text = shown,
                        style =
                            ArabicTypography.scaledTextStyle(
                                MaterialTheme.typography.bodyLarge,
                                shown,
                                targetLanguage,
                            ),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (!showOriginal && item.hasAlternateReading && !showReading) {
                    Text(
                        text = requireNotNull(item.readingText),
                        style =
                            ArabicTypography.scaledTextStyle(
                                MaterialTheme.typography.bodySmall,
                                item.readingText,
                                targetLanguage,
                            ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                val secondary = item.secondaryMeaning
                if (!showOriginal && secondary != null) {
                    Text(
                        text = secondary,
                        style =
                            ArabicTypography.scaledTextStyle(
                                MaterialTheme.typography.bodySmall,
                                secondary,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (showOriginal) {
                    Text(
                        text = stringResource(R.string.photo_text_original_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (item.hasAlternateReading && !showOriginal) {
                    TextButton(
                        onClick = onToggleReading,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.photo_text_toggle_reading),
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            if (canSpeak) {
                IconButton(onClick = onSpeak) {
                    Icon(
                        imageVector =
                            if (isSpeaking) Icons.Outlined.StopCircle
                            else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription =
                            stringResource(
                                if (isSpeaking) R.string.photo_text_stop_speaking
                                else R.string.photo_text_speak_block
                            ),
                        tint =
                            if (isSpeaking) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
