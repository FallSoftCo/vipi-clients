package co.fallsoft.vipi.chat

import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.registerViewportSpeech
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.media.VoiceCaptionOptInStore
import co.fallsoft.vipi.media.VoiceCaptionsOptInDialog
import co.fallsoft.vipi.media.VoiceNoteTranscriptController
import co.fallsoft.vipi.media.VoiceNoteTranscriptEngine
import co.fallsoft.vipi.media.VoiceTranscriptUiState
import co.fallsoft.vipi.media.sanitizeTranscriptPreview
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled

@Composable
internal fun rememberVoiceNoteTranscriptController(
    attachmentId: String,
    practiceLanguage: String,
    nativeLanguage: String,
    durationMs: Long,
    vault: VaultStore?,
    isPeerTrusted: () -> Boolean,
    engineOverride: VoiceNoteTranscriptEngine? = null,
    optInStoreOverride: VoiceCaptionOptInStore? = null,
): VoiceNoteTranscriptController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine =
        remember(context, engineOverride) {
            engineOverride ?: AndroidOfflineVoiceTranscriber(context.applicationContext)
        }
    val optInStore =
        remember(context, optInStoreOverride) {
            optInStoreOverride ?: VoiceCaptionOptInPrefs.shared(context)
        }
    val candidates =
        remember(practiceLanguage, nativeLanguage) { listOf(practiceLanguage, nativeLanguage) }
    val controller =
        remember(attachmentId, candidates, durationMs, vault, engine, optInStore, scope) {
            VoiceNoteTranscriptController(
                attachmentId = attachmentId,
                candidateLanguages = candidates,
                durationMs = durationMs,
                vault = vault,
                engine = engine,
                optInStore = optInStore,
                scope = scope,
                isPeerTrusted = isPeerTrusted,
                canRunTranscription = { !VoiceCallController.hasActiveCall() },
            )
        }
    val optInEnabled by optInStore.enabled.collectAsState()
    LaunchedEffect(controller, optInEnabled) {
        controller.onOptInChanged(optInEnabled)
        if (optInEnabled) controller.hydrateCachedIfAllowed()
    }
    DisposableEffect(controller) { onDispose { controller.cancel() } }
    return controller
}

internal fun shouldShowInstantVoicePreview(
    hasTrustedPeer: Boolean,
    sanitizedPreview: String?,
    expanded: Boolean,
    uiState: VoiceTranscriptUiState,
): Boolean =
    hasTrustedPeer &&
        sanitizedPreview != null &&
        !(expanded &&
            (uiState is VoiceTranscriptUiState.Ready ||
                uiState is VoiceTranscriptUiState.Transcribing))

/**
 * Pure presentation state for unified, card-free voice note captions flowing directly beneath the
 * waveform inside the message bubble. Zero "Hide captions", zero "Translate", zero language chips,
 * and zero "Hold card to reveal meaning" micro-labels.
 */
internal sealed interface VoiceNoteCaptionPresentation {
    data object Hidden : VoiceNoteCaptionPresentation

    data object Trigger : VoiceNoteCaptionPresentation

    data object Transcribing : VoiceNoteCaptionPresentation

    data class Caption(
        val text: String,
        val isInstantPreview: Boolean,
        val languageCode: String?,
        val isTruncated: Boolean,
    ) : VoiceNoteCaptionPresentation

    data class PackMissing(val missingLanguageCodes: List<String>) : VoiceNoteCaptionPresentation

    data object Failed : VoiceNoteCaptionPresentation
}

internal fun resolveVoiceNoteCaptionPresentation(
    hasTrustedPeer: Boolean,
    canShowTrigger: Boolean,
    sanitizedPreview: String?,
    previewLanguageCode: String?,
    expanded: Boolean,
    uiState: VoiceTranscriptUiState,
): VoiceNoteCaptionPresentation {
    if (!hasTrustedPeer) return VoiceNoteCaptionPresentation.Hidden
    if (uiState is VoiceTranscriptUiState.Ready && uiState.metadata.fullText.isNotBlank()) {
        return VoiceNoteCaptionPresentation.Caption(
            text = uiState.metadata.fullText,
            isInstantPreview = false,
            languageCode = uiState.metadata.languageCode,
            isTruncated = uiState.metadata.isTruncated,
        )
    }
    if (expanded) {
        when (uiState) {
            VoiceTranscriptUiState.Transcribing -> return VoiceNoteCaptionPresentation.Transcribing
            is VoiceTranscriptUiState.LanguagePackMissing ->
                return VoiceNoteCaptionPresentation.PackMissing(uiState.missingLanguageCodes)
            is VoiceTranscriptUiState.Failed -> return VoiceNoteCaptionPresentation.Failed
            VoiceTranscriptUiState.Idle,
            VoiceTranscriptUiState.Unavailable,
            is VoiceTranscriptUiState.Ready -> Unit
        }
    }
    if (sanitizedPreview != null) {
        return VoiceNoteCaptionPresentation.Caption(
            text = sanitizedPreview,
            isInstantPreview = true,
            languageCode = previewLanguageCode,
            isTruncated = false,
        )
    }
    return if (canShowTrigger) VoiceNoteCaptionPresentation.Trigger
    else VoiceNoteCaptionPresentation.Hidden
}

internal data class VoiceNoteCaptionParams(
    val outgoing: Boolean,
    val elapsedMs: Long,
    val practiceLanguage: String,
    val nativeLanguage: String,
    val translation: ConversationTranslation?,
    val globalShowingMeaning: Boolean = false,
    val instantTranscriptPreview: String? = null,
    val instantTranscriptLang: String? = null,
    val gestures: FullMessageGestures? = null,
    val audio: ConversationAutoplay? = null,
    val accessibilityContext: String? = null,
)

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun VoiceNoteCaptionSection(
    controller: VoiceNoteTranscriptController,
    params: VoiceNoteCaptionParams,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    onCaptionResolved: ((text: String?, renderId: String?) -> Unit)? = null,
    openAudio: suspend () -> ParcelFileDescriptor,
) {
    val instantPreview =
        remember(params.instantTranscriptPreview) {
            sanitizeTranscriptPreview(params.instantTranscriptPreview)
        }
    val presentation =
        resolveVoiceNoteCaptionPresentation(
            hasTrustedPeer = controller.hasTrustedPeer,
            canShowTrigger = controller.canShowTrigger,
            sanitizedPreview = instantPreview,
            previewLanguageCode = params.instantTranscriptLang,
            expanded = controller.expanded,
            uiState = controller.uiState,
        )
    val captionRenderId = "voice-caption:${controller.attachmentId}"
    val resolvedCaptionText = (presentation as? VoiceNoteCaptionPresentation.Caption)?.text
    LaunchedEffect(resolvedCaptionText, captionRenderId) {
        onCaptionResolved?.invoke(resolvedCaptionText, resolvedCaptionText?.let { captionRenderId })
    }
    DisposableEffect(controller.attachmentId) {
        onDispose { onCaptionResolved?.invoke(null, null) }
    }

    if (presentation != VoiceNoteCaptionPresentation.Hidden) {
        Column(
            modifier =
                Modifier.widthIn(max = 520.dp)
                    .padding(top = 2.dp)
                    .testTag("voice-captions-card-${controller.attachmentId}"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VoiceNoteCaptionStateBody(
                controller = controller,
                presentation = presentation,
                params = params,
                captionRenderId = captionRenderId,
                motionEnabled = motionEnabled,
                openAudio = openAudio,
            )
        }
    }

    if (controller.canShowTrigger && controller.optInPromptVisible) {
        VoiceCaptionsOptInDialog(
            onConfirm = { controller.confirmOptInAndTranscribe(openAudio) },
            onDismiss = { controller.dismissOptInPrompt() },
        )
    }
}

@Composable
private fun VoiceNoteCaptionStateBody(
    controller: VoiceNoteTranscriptController,
    presentation: VoiceNoteCaptionPresentation,
    params: VoiceNoteCaptionParams,
    captionRenderId: String,
    motionEnabled: Boolean,
    openAudio: suspend () -> ParcelFileDescriptor,
) {
    when (presentation) {
        VoiceNoteCaptionPresentation.Hidden -> Unit
        VoiceNoteCaptionPresentation.Trigger -> {
            val captionLabel = stringResource(R.string.voice_captions_show)
            Text(
                text = captionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier.testTag("voice-captions-toggle-${controller.attachmentId}")
                        .clickable(role = Role.Button, onClickLabel = captionLabel) {
                            controller.onCaptionTriggerClick(openAudio)
                        }
                        .semantics { contentDescription = captionLabel }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        VoiceNoteCaptionPresentation.Transcribing -> {
            Row(
                modifier =
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("voice-captions-loading"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.75.dp)
                Text(
                    text = stringResource(R.string.voice_captions_loading),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { controller.onCaptionTriggerClick(openAudio) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text(
                        stringResource(R.string.cancel_action),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        is VoiceNoteCaptionPresentation.PackMissing ->
            VoiceNoteCaptionPackMissing(
                missingLanguageCodes = presentation.missingLanguageCodes,
                onRetry = { controller.retry(openAudio) },
            )
        VoiceNoteCaptionPresentation.Failed -> {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text(
                    text = stringResource(R.string.voice_captions_failed),
                    modifier =
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag("voice-captions-error"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { controller.retry(openAudio) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                ) {
                    Text(
                        stringResource(R.string.try_again),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        is VoiceNoteCaptionPresentation.Caption ->
            VoiceNoteCaptionTextBody(
                presentation = presentation,
                captionRenderId = captionRenderId,
                params = params,
                motionEnabled = motionEnabled,
                openAudio = openAudio,
            )
    }
}

@Composable
private fun VoiceNoteCaptionPackMissing(
    missingLanguageCodes: List<String>,
    onRetry: () -> Unit,
) {
    val missingNames = missingLanguageCodes.map { languageName(it) }.distinct()
    val formattedLangs =
        when (missingNames.size) {
            0 -> ""
            1 -> missingNames.first()
            else -> missingNames.joinToString(" / ")
        }
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(
            text =
                if (formattedLangs.isNotEmpty()) {
                    stringResource(R.string.voice_captions_pack_missing, formattedLangs)
                } else {
                    stringResource(R.string.voice_captions_pack_missing_generic)
                },
            modifier =
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("voice-captions-pack-missing"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = onRetry,
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
        ) {
            Text(stringResource(R.string.try_again), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun VoiceNoteCaptionTextBody(
    presentation: VoiceNoteCaptionPresentation.Caption,
    captionRenderId: String,
    params: VoiceNoteCaptionParams,
    motionEnabled: Boolean,
    openAudio: suspend () -> ParcelFileDescriptor,
) {
    AnimatedVisibility(
        visible = true,
        enter =
            expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier =
                    Modifier.registerViewportSpeech(
                            id = "vn:$captionRenderId",
                            text = presentation.text,
                            language =
                                presentation.languageCode?.takeIf { it.isNotBlank() }
                                    ?: params.practiceLanguage,
                            sourceKind = ViewportSpeechMatcherCore.SourceKind.VOICE_NOTE_CAPTION,
                            hasReferenceAudio = true,
                            loadReferencePfd = { openAudio() },
                            onPracticed = { practiced ->
                                params.translation?.recordProducedOutgoing(
                                    sourceId = "shadow:$captionRenderId",
                                    text = practiced,
                                )
                            },
                        )
                        .testTag("voice-captions-body")
            ) {
                val translation = params.translation
                val gestures = params.gestures
                val audio = params.audio
                if (translation != null && gestures != null && audio != null) {
                    FullMessageBubble(
                        text = presentation.text,
                        id = captionRenderId,
                        translation = translation,
                        gestures = gestures,
                        audio = audio,
                        accessibilityContext = params.accessibilityContext,
                        horizontalPadding = 12.dp,
                        topPadding = 4.dp,
                        bottomPadding = 2.dp,
                    ) {}
                } else {
                    Text(
                        text = presentation.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
            if (presentation.isTruncated) {
                Text(
                    text = stringResource(R.string.voice_captions_truncated_notice),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
        }
    }
}
