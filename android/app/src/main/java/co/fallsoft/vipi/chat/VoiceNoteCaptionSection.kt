package co.fallsoft.vipi.chat

import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ProsodyMirrorPracticeSheet
import co.fallsoft.vipi.immersion.VoiceTranscriptImmersion
import co.fallsoft.vipi.immersion.VoiceTranscriptTranslationResult
import co.fallsoft.vipi.immersion.VoiceTranscriptTranslationStatus
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.registerViewportSpeech
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.media.VoiceCaptionOptInStore
import co.fallsoft.vipi.media.VoiceCaptionsOptInDialog
import co.fallsoft.vipi.media.VoiceNoteTranscriptController
import co.fallsoft.vipi.media.VoiceNoteTranscriptEngine
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSync
import co.fallsoft.vipi.media.VoiceTranscriptUiState
import co.fallsoft.vipi.media.sanitizeTranscriptPreview
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.ui.VipiHaptics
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

/**
 * Subtle voice caption trigger + calm collapsible transcript card rendered cleanly OUTSIDE the
 * compact `216dp` voice bubble (`message-row-*`) so `VoiceBubbleBoundsDeviceTest` and Wave 5A-3
 * active-playback speed controls stay completely unaffected.
 */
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

@Composable
internal fun VoiceNoteCaptionSection(
    controller: VoiceNoteTranscriptController,
    outgoing: Boolean,
    elapsedMs: Long,
    practiceLanguage: String,
    nativeLanguage: String,
    translation: ConversationTranslation?,
    globalShowingMeaning: Boolean = false,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    instantTranscriptPreview: String? = null,
    instantTranscriptLang: String? = null,
    openAudio: suspend () -> ParcelFileDescriptor,
) {
    val instantPreview =
        remember(instantTranscriptPreview) { sanitizeTranscriptPreview(instantTranscriptPreview) }
    val showInstantPreview =
        shouldShowInstantVoicePreview(
            hasTrustedPeer = controller.hasTrustedPeer,
            sanitizedPreview = instantPreview,
            expanded = controller.expanded,
            uiState = controller.uiState,
        )
    if (!controller.canShowTrigger && !showInstantPreview) return

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        if (outgoing) Spacer(Modifier.width(32.dp))
        Column(
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 300.dp),
            horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showInstantPreview && instantPreview != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
                    border =
                        BorderStroke(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                    modifier =
                        Modifier.widthIn(max = 300.dp)
                            .testTag("voice-instant-caption-${controller.attachmentId}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ClosedCaption,
                            contentDescription =
                                instantTranscriptLang
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let {
                                        languageName(it)
                                    },
                            modifier = Modifier.padding(top = 1.dp).size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = instantPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (controller.canShowTrigger) {
                val toggleLabel =
                    stringResource(
                        if (controller.expanded) R.string.voice_captions_hide
                        else R.string.voice_captions_show
                    )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                    border =
                        BorderStroke(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        ),
                    modifier =
                        Modifier.testTag("voice-captions-toggle-${controller.attachmentId}")
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = toggleLabel) {
                                controller.onCaptionTriggerClick(openAudio)
                            }
                            .semantics(mergeDescendants = true) {
                                contentDescription = toggleLabel
                            },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ClosedCaption,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = toggleLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = controller.expanded,
                    enter =
                        expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                            fadeIn(VipiMotion.fadeSpec(motionEnabled)),
                    exit =
                        shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                            fadeOut(VipiMotion.fadeSpec(motionEnabled)),
                ) {
                    VoiceNoteTranscriptCard(
                        controller = controller,
                        elapsedMs = elapsedMs,
                        practiceLanguage = practiceLanguage,
                        nativeLanguage = nativeLanguage,
                        translation = translation,
                        globalShowingMeaning = globalShowingMeaning,
                        motionEnabled = motionEnabled,
                        openAudio = openAudio,
                    )
                }
            }
        }
        if (!outgoing) Spacer(Modifier.width(32.dp))
    }

    if (controller.canShowTrigger && controller.optInPromptVisible) {
        VoiceCaptionsOptInDialog(
            onConfirm = { controller.confirmOptInAndTranscribe(openAudio) },
            onDismiss = { controller.dismissOptInPrompt() },
        )
    }
}

@Composable
private fun VoiceNoteTranscriptCard(
    controller: VoiceNoteTranscriptController,
    elapsedMs: Long,
    practiceLanguage: String,
    nativeLanguage: String,
    translation: ConversationTranslation?,
    globalShowingMeaning: Boolean,
    motionEnabled: Boolean,
    openAudio: suspend () -> ParcelFileDescriptor,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier =
            Modifier.widthIn(min = 196.dp, max = 300.dp)
                .testTag("voice-captions-card-${controller.attachmentId}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val state = controller.uiState) {
                VoiceTranscriptUiState.Transcribing -> {
                    Row(
                        modifier = Modifier.testTag("voice-captions-loading"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.75.dp)
                        Text(
                            text = stringResource(R.string.voice_captions_loading),
                            modifier = Modifier.weight(1f),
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
                is VoiceTranscriptUiState.LanguagePackMissing -> {
                    val missingNames =
                        state.missingLanguageCodes.map { languageName(it) }.distinct()
                    val formattedLangs =
                        when (missingNames.size) {
                            0 -> ""
                            1 -> missingNames.first()
                            else -> missingNames.joinToString(" / ")
                        }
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
                        onClick = { controller.retry(openAudio) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text(
                            stringResource(R.string.try_again),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                is VoiceTranscriptUiState.Failed -> {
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
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        Text(
                            stringResource(R.string.try_again),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                is VoiceTranscriptUiState.Ready -> {
                    VoiceTranscriptReadyContent(
                        controller = controller,
                        metadata = state.metadata,
                        elapsedMs = elapsedMs,
                        practiceLanguage = practiceLanguage,
                        nativeLanguage = nativeLanguage,
                        translation = translation,
                        globalShowingMeaning = globalShowingMeaning,
                        motionEnabled = motionEnabled,
                        openAudio = openAudio,
                    )
                }
                VoiceTranscriptUiState.Idle,
                VoiceTranscriptUiState.Unavailable -> Unit
            }
        }
    }
}

@Composable
private fun Modifier.voiceCaptionViewportSpeech(
    attachmentId: String,
    metadata: VoiceTranscriptMetadata,
    showingTranslated: Boolean,
    translated: VoiceTranscriptTranslationResult?,
    openAudio: suspend () -> ParcelFileDescriptor,
): Modifier {
    val translatedBody = if (showingTranslated) translated?.translatedText else null
    val language =
        if (showingTranslated && translated != null) translated.targetLanguage
        else metadata.languageCode
    val readingHint = if (showingTranslated) translated?.readingText else null
    return registerViewportSpeech(
        id = "vn:$attachmentId",
        text = translatedBody ?: metadata.fullText,
        language = language,
        readingHint = readingHint,
        sourceKind = ViewportSpeechMatcherCore.SourceKind.VOICE_NOTE_CAPTION,
        hasReferenceAudio = true,
        loadReferencePfd = { openAudio() },
    )
}

@Composable
private fun VoiceTranscriptReadyContent(
    controller: VoiceNoteTranscriptController,
    metadata: VoiceTranscriptMetadata,
    elapsedMs: Long,
    practiceLanguage: String,
    nativeLanguage: String,
    translation: ConversationTranslation?,
    globalShowingMeaning: Boolean,
    motionEnabled: Boolean,
    openAudio: suspend () -> ParcelFileDescriptor,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var translateToggled by
        remember(controller.attachmentId, metadata.fullText) {
            mutableStateOf(false)
        }
    var holdingReveal by
        remember(controller.attachmentId, metadata.fullText) {
            mutableStateOf(false)
        }
    var translationMissingNotice by
        remember(controller.attachmentId, metadata.fullText) {
            mutableStateOf(false)
        }
    var translationResult by
        remember(controller.attachmentId, metadata.fullText, practiceLanguage, nativeLanguage) {
            mutableStateOf<VoiceTranscriptTranslationResult?>(null)
        }
    var showShadowSheet by
        remember(controller.attachmentId, metadata.fullText) { mutableStateOf(false) }

    LaunchedEffect(
        metadata.fullText,
        metadata.languageCode,
        practiceLanguage,
        nativeLanguage,
        translation,
        translation?.modelRevision,
    ) {
        translationResult =
            VoiceTranscriptImmersion.translateOffline(
                context = context,
                text = metadata.fullText,
                spokenLanguage = metadata.languageCode,
                practiceLanguage = practiceLanguage,
                nativeLanguage = nativeLanguage,
                translator = translation?.translator,
            )
        if (translationResult?.isReady == true) {
            translationMissingNotice = false
        }
    }

    val translated = translationResult
    val canRevealTranslation = translated?.isReady == true
    val showingTranslated =
        canRevealTranslation && (translateToggled xor (holdingReveal || globalShowingMeaning))
    val otherInstalledLang =
        controller.installedCandidateLocales
            .firstOrNull { it.languageCode != metadata.languageCode }
            ?.languageCode
    val canOfferTranslate =
        translation != null &&
            practiceLanguage.isNotBlank() &&
            nativeLanguage.isNotBlank() &&
            practiceLanguage != nativeLanguage

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val spokenLangLabel = languageName(metadata.languageCode)
        val badgeModifier =
            if (otherInstalledLang != null) {
                Modifier.clip(CircleShape)
                    .clickable(role = Role.Button) {
                        controller.switchSpokenLanguage(otherInstalledLang, openAudio)
                    }
                    .testTag("voice-captions-lang-switch-${controller.attachmentId}")
            } else {
                Modifier
            }
        Row(
            modifier = badgeModifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text =
                    if (showingTranslated) {
                        stringResource(
                            R.string.voice_captions_translated_badge,
                            languageName(translated.targetLanguage),
                        )
                    } else {
                        spokenLangLabel
                    },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color =
                    if (showingTranslated) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (otherInstalledLang != null && !showingTranslated) {
                Icon(
                    imageVector = Icons.Outlined.SwapHoriz,
                    contentDescription = stringResource(R.string.voice_captions_switch_language),
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        VoiceTranscriptHeaderActions(
            attachmentId = controller.attachmentId,
            canShadow = controller.hasTrustedPeer,
            canOfferTranslate = canOfferTranslate,
            translateToggled = translateToggled,
            onShadow = { showShadowSheet = true },
            onToggleTranslate = {
                if (canRevealTranslation) {
                    translateToggled = !translateToggled
                    translationMissingNotice = false
                } else if (
                    translated?.status == VoiceTranscriptTranslationStatus.MODEL_NOT_DOWNLOADED
                ) {
                    translationMissingNotice = true
                }
            },
        )
    }

    val activeIndex = VoiceTranscriptSync.activeSegmentIndex(metadata.segments, elapsedMs)
    val highlightBg = MaterialTheme.colorScheme.secondaryContainer
    val highlightFg = MaterialTheme.colorScheme.onSecondaryContainer
    val originalAnnotated =
        remember(metadata, activeIndex, highlightBg, highlightFg) {
            buildAnnotatedString {
                metadata.segments.forEachIndexed { idx, segment ->
                    if (idx > 0) append(' ')
                    val start = length
                    append(segment.text)
                    if (idx == activeIndex) {
                        addStyle(
                            SpanStyle(
                                background = highlightBg,
                                color = highlightFg,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            start,
                            length,
                        )
                    }
                }
            }
        }

    val holdActionLabel =
        stringResource(
            if (translateToggled) R.string.voice_captions_hold_original
            else R.string.voice_captions_hold_translate
        )
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(max = 160.dp)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                .then(
                    if (canRevealTranslation) {
                        Modifier.pointerInput(controller.attachmentId, metadata.fullText) {
                                detectTapGestures(
                                    onLongPress = {
                                        VipiHaptics.immersionRevealHold(view)
                                        holdingReveal = true
                                    },
                                    onPress = {
                                        try {
                                            tryAwaitRelease()
                                        } finally {
                                            holdingReveal = false
                                        }
                                    },
                                )
                            }
                            .semantics {
                                customActions =
                                    listOf(
                                        CustomAccessibilityAction(holdActionLabel) {
                                            translateToggled = !translateToggled
                                            true
                                        }
                                    )
                            }
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .voiceCaptionViewportSpeech(
                    attachmentId = controller.attachmentId,
                    metadata = metadata,
                    showingTranslated = showingTranslated,
                    translated = translated,
                    openAudio = openAudio,
                )
                .testTag("voice-captions-body")
    ) {
        AnimatedContent(
            targetState = showingTranslated,
            transitionSpec = {
                fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)) togetherWith
                    fadeOut(VipiMotion.inkCrossfadeSpec(motionEnabled))
            },
            label = "VoiceTranscriptFace",
        ) { isTranslated ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isTranslated && translated?.translatedText != null) {
                    Text(
                        text = translated.translatedText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!translated.readingText.isNullOrBlank()) {
                        Text(
                            text = translated.readingText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Text(
                        text = originalAnnotated,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    if (translationMissingNotice) {
        Text(
            text = stringResource(R.string.voice_captions_translation_missing),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (canRevealTranslation) {
        Text(
            text = holdActionLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (metadata.isTruncated) {
        Text(
            text = stringResource(R.string.voice_captions_truncated_notice),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showShadowSheet) {
        ProsodyMirrorPracticeSheet(
            phraseText = metadata.fullText,
            openReferenceAudio = openAudio,
            onPracticed = { practiced ->
                translation?.recordProducedOutgoing(
                    sourceId = "shadow:${controller.attachmentId}",
                    text = practiced,
                )
            },
            onDismiss = { showShadowSheet = false },
        )
    }
}

@Composable
private fun VoiceTranscriptHeaderActions(
    attachmentId: String,
    canShadow: Boolean,
    canOfferTranslate: Boolean,
    translateToggled: Boolean,
    onShadow: () -> Unit,
    onToggleTranslate: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (canShadow) {
            val shadowLabel = stringResource(R.string.prosody_shadow_action)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    Modifier.testTag("voice-captions-shadow-$attachmentId")
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = shadowLabel,
                            onClick = onShadow,
                        ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = shadowLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (canOfferTranslate) {
            val translateLabel =
                stringResource(
                    if (translateToggled) R.string.voice_captions_show_original
                    else R.string.voice_captions_translate
                )
            Surface(
                shape = CircleShape,
                color =
                    if (translateToggled) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    Modifier.testTag("voice-captions-translate-$attachmentId")
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = translateLabel,
                            onClick = onToggleTranslate,
                        ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Translate,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint =
                            if (translateToggled) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = translateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color =
                            if (translateToggled) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
