package co.fallsoft.vipi.immersion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.IntelligibilityIpaDiffCore
import kotlinx.coroutines.launch

/**
 * Pure UI state for Wave 2F Photo Vision Blur-to-Recall active production (`$0` server cost,
 * offline, zero `100/24h` immersion quota). Delegates grading to
 * [IntelligibilityIpaDiffCore.evaluateRecallAttempt].
 */
@Stable
internal class PhotoVisionRecallState {
    var recallMode by mutableStateOf(false)
        private set

    var revealedTagIds by mutableStateOf<Set<String>>(emptySet())
        private set

    var activeTagId by mutableStateOf<String?>(null)
        private set

    var attemptText by mutableStateOf("")

    var lastOutcome by mutableStateOf<IntelligibilityIpaDiffCore.RecallOutcome?>(null)
        private set

    fun toggleRecallMode() {
        recallMode = !recallMode
        revealedTagIds = emptySet()
        activeTagId = null
        attemptText = ""
        lastOutcome = null
    }

    fun reset() {
        recallMode = false
        revealedTagIds = emptySet()
        activeTagId = null
        attemptText = ""
        lastOutcome = null
    }

    fun isBlurred(tagId: String): Boolean = recallMode && tagId !in revealedTagIds

    fun selectForRecall(tagId: String) {
        activeTagId = tagId
        attemptText = ""
        lastOutcome = null
    }

    fun dismissPrompt() {
        activeTagId = null
        attemptText = ""
        lastOutcome = null
    }

    fun revealTag(tagId: String) {
        revealedTagIds = revealedTagIds + tagId
        if (activeTagId == tagId) {
            activeTagId = null
            attemptText = ""
            lastOutcome = null
        }
    }

    fun submitAttempt(
        tagId: String,
        targetText: String,
        onExactGraduate: ((String) -> Unit)? = null,
    ): IntelligibilityIpaDiffCore.RecallOutcome {
        val outcome =
            IntelligibilityIpaDiffCore.evaluateRecallAttempt(
                target = targetText,
                attempt = attemptText,
            )
        lastOutcome = outcome
        when (outcome) {
            IntelligibilityIpaDiffCore.RecallOutcome.EXACT -> {
                revealedTagIds = revealedTagIds + tagId
                onExactGraduate?.invoke(targetText)
            }
            IntelligibilityIpaDiffCore.RecallOutcome.CLOSE_DIACRITIC -> {
                revealedTagIds = revealedTagIds + tagId
            }
            IntelligibilityIpaDiffCore.RecallOutcome.RETRY -> Unit
        }
        return outcome
    }
}

@Composable
internal fun PhotoVisionRecallToggle(state: PhotoVisionOverlayState) {
    val active = state.recall.recallMode
    val accent = PhotoOverlayChromeAccent
    val containerColor = if (active) Color(0xD91A1A20) else Color(0x99141418)
    val borderColor = if (active) accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.22f)
    val toggleDesc =
        stringResource(
            if (active) R.string.photo_vision_recall_toggle_on
            else R.string.photo_vision_recall_toggle_off
        )

    Box(
        modifier =
            Modifier.heightIn(min = 48.dp)
                .toggleable(
                    value = active,
                    role = Role.Switch,
                    onValueChange = { state.recall.toggleRecallMode() },
                )
                .semantics { contentDescription = toggleDesc }
                .padding(horizontal = 2.dp, vertical = 6.dp)
                .testTag("photo-vision-recall-toggle"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.clip(CircleShape)
                    .background(containerColor)
                    .border(1.dp, borderColor, CircleShape)
                    .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = null,
                tint = if (active) accent else Color.White.copy(alpha = 0.84f),
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.photo_vision_recall_toggle),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun PhotoVisionRecallPromptBar(
    resolved: ResolvedPhotoTag,
    recallState: PhotoVisionRecallState,
    onExactGraduate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val promptHint = resolved.knownText.ifBlank { resolved.tag.label }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xEB141418),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth().testTag("photo-vision-recall-bar"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.photo_vision_recall_prompt, promptHint),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { recallState.revealTag(resolved.tag.id) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("photo-vision-recall-reveal"),
                ) {
                    Text(
                        text = stringResource(R.string.photo_vision_recall_reveal),
                        color = PhotoOverlayChromeAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = recallState.attemptText,
                    onValueChange = { recallState.attemptText = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.photo_vision_recall_placeholder),
                            color = Color.White.copy(alpha = 0.54f),
                            fontSize = 14.sp,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                recallState.submitAttempt(
                                    tagId = resolved.tag.id,
                                    targetText = resolved.targetText,
                                    onExactGraduate = onExactGraduate,
                                )
                            }
                        ),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = PhotoOverlayChromeAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                        ),
                    modifier = Modifier.weight(1f).testTag("photo-vision-recall-input"),
                )
                TextButton(
                    onClick = {
                        recallState.submitAttempt(
                            tagId = resolved.tag.id,
                            targetText = resolved.targetText,
                            onExactGraduate = onExactGraduate,
                        )
                    },
                    modifier = Modifier.testTag("photo-vision-recall-check"),
                ) {
                    Text(
                        text = stringResource(R.string.photo_vision_recall_check),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            val outcome = recallState.lastOutcome
            if (outcome != null) {
                val (msgRes, tint) =
                    when (outcome) {
                        IntelligibilityIpaDiffCore.RecallOutcome.EXACT ->
                            R.string.photo_vision_recall_exact to Color(0xFF7CE8A4)
                        IntelligibilityIpaDiffCore.RecallOutcome.CLOSE_DIACRITIC ->
                            R.string.photo_vision_recall_close to PhotoOverlayChromeAccent
                        IntelligibilityIpaDiffCore.RecallOutcome.RETRY ->
                            R.string.photo_vision_recall_retry to Color(0xFFFFB4A2)
                    }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (outcome == IntelligibilityIpaDiffCore.RecallOutcome.EXACT) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = stringResource(msgRes, resolved.targetText),
                        style = MaterialTheme.typography.bodySmall,
                        color = tint,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PhotoVisionRecallPromptHost(
    state: PhotoVisionOverlayState,
    resolvedById: Map<String, ResolvedPhotoTag>,
    modifier: Modifier = Modifier,
) {
    val recallTarget = state.recall.activeTagId?.let { resolvedById[it] } ?: return
    if (!state.recall.recallMode) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    PhotoVisionRecallPromptBar(
        resolved = recallTarget,
        recallState = state.recall,
        onExactGraduate = { producedText ->
            val vault = state.vault ?: return@PhotoVisionRecallPromptBar
            val sourceId = "photo-recall:${state.attachmentId}:${recallTarget.tag.id}"
            val token = PhotoVisionCache.currentDeletionToken()
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                if (PhotoVisionCache.currentDeletionToken() == token) {
                    co.fallsoft.vipi.core.suspendRunCatching {
                        EncounteredVocabStore.recordProducedText(
                            vault = vault,
                            sourceId = sourceId,
                            targetLanguage = state.targetLanguage,
                            text = producedText,
                        )
                    }
                }
            }
        },
        modifier = modifier,
    )
}

internal fun resolvePinDisplayForRecall(
    state: PhotoVisionOverlayState,
    resolved: ResolvedPhotoTag,
): ResolvedPhotoTag =
    if (state.recall.isBlurred(resolved.tag.id)) {
        resolved.copy(targetText = "•••", readingText = null)
    } else {
        resolved
    }

internal fun handlePinTapWithRecall(state: PhotoVisionOverlayState, resolved: ResolvedPhotoTag) {
    if (state.recall.isBlurred(resolved.tag.id)) {
        state.recall.selectForRecall(resolved.tag.id)
        state.selectedTagId = resolved.tag.id
    } else {
        state.onTapPin(resolved)
    }
}

@Composable
internal fun PhotoVisionPinsAndRecallLayer(
    state: PhotoVisionOverlayState,
    placedPins: List<ResolvedPinLayout>,
    resolvedById: Map<String, ResolvedPhotoTag>,
    activeHighlightId: String?,
    speakingTagId: String?,
    motionEnabled: Boolean,
    onMeasured: (String, androidx.compose.ui.unit.IntSize) -> Unit,
    promptModifier: Modifier = Modifier,
) {
    placedPins.forEachIndexed { index, pin ->
        val resolved = resolvedById[pin.id] ?: return@forEachIndexed
        androidx.compose.runtime.key(pin.id) {
            PhotoVisionFloatingPin(
                pin = pin,
                resolved = resolvePinDisplayForRecall(state, resolved),
                showReading = !state.recall.isBlurred(pin.id) && pin.id in state.showReadingIds,
                active = activeHighlightId == pin.id || state.recall.activeTagId == pin.id,
                speaking = speakingTagId == pin.id,
                pinIndex = index,
                peeking = state.peekingTagId == pin.id,
                motionEnabled = motionEnabled,
                onMeasured = { onMeasured(pin.id, it) },
                onTap = { handlePinTapWithRecall(state, resolved) },
                onPeekStart = {
                    state.peekingTagId = pin.id
                    state.selectedTagId = pin.id
                },
                onPeekEnd = { if (state.peekingTagId == pin.id) state.peekingTagId = null },
                onTogglePeek = { state.onTogglePeek(pin.id) },
                onToggleReading = { state.onToggleReading(pin.id) },
            )
        }
    }
    PhotoVisionRecallPromptHost(
        state = state,
        resolvedById = resolvedById,
        modifier = promptModifier,
    )
}
