package co.fallsoft.vipi.immersion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.quota.QuotaEvaluationOutcome
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.ConversationSpeech
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

/** UI-ready OCR block enriched with offline translation, reading guide, contrast style, and fit. */
internal data class TranslatedOcrBlock(
    val block: MergedOcrBlock,
    val sourceLanguage: String,
    val targetText: String,
    val knownText: String,
    val readingText: String?,
    val targetTranslated: Boolean,
    val knownTranslated: Boolean,
    val appearance: OverlayAppearance,
    val expansionFit: ExpansionFitResult,
    val backgroundStats: BackgroundSampleStats,
) {
    val hasAlternateReading: Boolean
        get() = !readingText.isNullOrBlank() && readingText != targetText

    fun displayText(showReading: Boolean): String =
        if (showReading && hasAlternateReading) requireNotNull(readingText) else targetText

    fun isSpeakableInTarget(targetLanguage: String): Boolean =
        targetTranslated ||
            canonicalLanguageTag(sourceLanguage) == canonicalLanguageTag(targetLanguage)

    /** Secondary reference text (known-language meaning or original source text when distinct). */
    val secondaryMeaning: String?
        get() =
            when {
                knownText.isNotBlank() && knownText != targetText -> knownText
                block.text.isNotBlank() && block.text != targetText -> block.text
                else -> null
            }
}

internal sealed interface PhotoTextOverlayPhase {
    data object Off : PhotoTextOverlayPhase

    data object Recognizing : PhotoTextOverlayPhase

    data class DownloadingModel(val script: MlKitOcrScript, val progress: Float?) :
        PhotoTextOverlayPhase

    data class DownloadingInBackground(val script: MlKitOcrScript) : PhotoTextOverlayPhase

    data class UnsupportedScript(val unsupportedLanguages: List<String>) : PhotoTextOverlayPhase

    data object ModuleUnavailable : PhotoTextOverlayPhase

    data object NoTextFound : PhotoTextOverlayPhase

    data object QuotaPaused : PhotoTextOverlayPhase

    data class Ready(
        val sceneMode: PhotoSceneMode,
        val presentationMode: PhotoTextPresentationMode,
        val blocks: List<TranslatedOcrBlock>,
        val allMergedBlocks: List<MergedOcrBlock>,
        val sheetOpen: Boolean,
    ) : PhotoTextOverlayPhase
}

internal fun MergedOcrBlock.toPhotoVisionTag(): PhotoVisionTag =
    PhotoVisionTag(
        id = id,
        kind = PhotoVisionKind.TEXT,
        label = text,
        score = (confidence * 100f).roundToInt().coerceIn(1, 100),
        bbox = bounds,
        anchor = PhotoVisionAnchor(bounds.centerX, bounds.centerY),
        script = script,
    )

/**
 * On-demand state & scene-routing controller for Phase 5B Photo Text OCR Immersion.
 *
 * Always initializes to [PhotoTextOverlayPhase.Off] so `FullScreenPhotoViewer` stays completely
 * clean by default with zero auto-overlay clutter until the user taps the `"Text"` header toggle.
 */
@Stable
internal class PhotoTextOverlayController(
    val attachmentId: String,
    val targetLanguage: String,
    val knownLanguage: String,
    val translation: ConversationTranslation? = null,
    val audio: ConversationAutoplay? = null,
    private val speechOverride: ConversationSpeech? = null,
    internal val quota: ImmersionQuotaController? = null,
    private val resolveBlocksFn:
        suspend (
            blocks: List<MergedOcrBlock>,
            targetLanguage: String,
            knownLanguage: String,
        ) -> List<ResolvedPhotoTag> =
        { _, _, _ ->
            emptyList()
        },
) {
    private val speechClient: ConversationSpeech?
        get() = speechOverride ?: audio?.speech

    private var runEpoch = 0L
    private var cachedRecognition: PhotoTextRecognitionOutcome.Ready? = null

    var active by mutableStateOf(false)
        private set

    var phase by mutableStateOf<PhotoTextOverlayPhase>(PhotoTextOverlayPhase.Off)
        private set

    var holdingOriginal by mutableStateOf(false)
        private set

    var holdingBlockId by mutableStateOf<String?>(null)
        private set

    var peekingBlockId by mutableStateOf<String?>(null)
        private set

    var showReadingIds by mutableStateOf<Set<String>>(emptySet())
        private set

    var statusDismissed by mutableStateOf(false)
        private set

    val isBusy: Boolean
        get() =
            phase is PhotoTextOverlayPhase.Recognizing ||
                phase is PhotoTextOverlayPhase.DownloadingModel

    internal val quotaItemId: String
        get() = ImmersionQuotaController.photoOcrItemId(attachmentId)

    private fun preflightPhotoQuota(): Boolean {
        val controller = quota ?: return true
        if (cachedRecognition != null && controller.isItemCountedInWindow(quotaItemId)) {
            controller.recordExemptInteraction(
                ImmersionInteractionEvent.RERENDER_EXISTING,
                quotaItemId,
            )
            return true
        }
        val decision =
            controller.preflightCountableImmersion(
                itemId = quotaItemId,
                event = ImmersionInteractionEvent.PHOTO_OCR_IMMERSION,
                isExplicitUserIntent = true,
            )
        if (
            decision.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                decision.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT
        ) {
            phase = PhotoTextOverlayPhase.QuotaPaused
            return false
        }
        return true
    }

    private fun commitPhotoQuota(blocks: List<TranslatedOcrBlock>): Boolean {
        val controller = quota ?: return true
        val anyTranslated = blocks.any { it.targetTranslated || it.knownTranslated }
        if (!anyTranslated) {
            controller.recordExemptInteraction(
                ImmersionInteractionEvent.ALREADY_IN_TARGET_LANGUAGE,
                quotaItemId,
            )
            return true
        }
        val decision =
            controller.commitCountableImmersion(
                itemId = quotaItemId,
                event = ImmersionInteractionEvent.PHOTO_OCR_IMMERSION,
                isExplicitUserIntent = true,
            )
        if (
            decision.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                decision.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT
        ) {
            phase = PhotoTextOverlayPhase.QuotaPaused
            return false
        }
        return true
    }

    /** Raw normalized OCR lines from the latest completed scan (reused by receipt detection). */
    val recognizedRawLines: List<OcrLineInput>
        get() = cachedRecognition?.rawLines.orEmpty()

    /** Active OCR content blocks exposed to `PhotoVisionOverlay` for object-pin coexistence. */
    val activeContentBlocks: List<MergedOcrBlock>
        get() =
            when (val current = phase) {
                is PhotoTextOverlayPhase.Ready -> current.blocks.map { it.block }
                else -> emptyList()
            }

    fun speechPrefix(): String = "photo-text:$attachmentId:"

    fun blockSpeechKey(blockId: String): String = "${speechPrefix()}$blockId"

    fun fullSheetSpeechKey(): String = "${speechPrefix()}all"

    fun speakingBlockId(): String? {
        val activeKey = speechClient?.activeMessage ?: return null
        val prefix = speechPrefix()
        if (!activeKey.startsWith(prefix)) return null
        val suffix = activeKey.removePrefix(prefix)
        return suffix.takeUnless { it == "all" }
    }

    fun isSpeakingFullSheet(): Boolean = speechClient?.activeMessage == fullSheetSpeechKey()

    /** Toggles on-demand photo text reading ON or OFF. */
    fun toggle() {
        if (active) {
            deactivate()
            return
        }
        active = true
        statusDismissed = false
        peekingBlockId = null
        holdingOriginal = false
        holdingBlockId = null
        val support = PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage, knownLanguage)
        phase =
            if (support.level == OcrScriptSupportLevel.UNSUPPORTED) {
                PhotoTextOverlayPhase.UnsupportedScript(support.unsupportedLanguages)
            } else {
                PhotoTextOverlayPhase.Recognizing
            }
    }

    /** Turns text reading OFF cleanly, clearing overlays, sheets, and photo-text speech. */
    fun deactivate() {
        runEpoch++
        active = false
        phase = PhotoTextOverlayPhase.Off
        holdingOriginal = false
        holdingBlockId = null
        peekingBlockId = null
        statusDismissed = false
        stopTextSpeech()
    }

    /**
     * Runs on-demand OCR (reusing session-cached OCR lines on re-toggle / translation updates),
     * translates blocks offline via [resolveBlocksFn] without triggering hidden model downloads,
     * and routes to [PhotoTextPresentationMode.INLINE_OVERLAY], [PhotoTextPresentationMode.SHEET],
     * or [PhotoTextPresentationMode.PEEK_CAPTION].
     */
    suspend fun runAnalysis(
        viewportImageWidthPx: Float,
        viewportImageHeightPx: Float,
        objectTags: List<PhotoVisionTag> = emptyList(),
        recognizeFn:
            suspend (onProgress: (PhotoTextOcrProgress) -> Unit) -> PhotoTextRecognitionOutcome,
    ) {
        if (!active) return
        val epoch = ++runEpoch
        val support = PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage, knownLanguage)
        if (!checkPreAnalysisGates(support)) return
        var reservationSettled = false
        try {
            reservationSettled =
                executeAnalysisGuarded(
                    epoch = epoch,
                    support = support,
                    viewportImageWidthPx = viewportImageWidthPx,
                    viewportImageHeightPx = viewportImageHeightPx,
                    objectTags = objectTags,
                    recognizeFn = recognizeFn,
                )
        } finally {
            if (!reservationSettled) {
                quota?.releaseCountableReservation(quotaItemId)
            }
        }
    }

    private suspend fun executeAnalysisGuarded(
        epoch: Long,
        support: OcrLanguagePairSupport,
        viewportImageWidthPx: Float,
        viewportImageHeightPx: Float,
        objectTags: List<PhotoVisionTag>,
        recognizeFn:
            suspend (onProgress: (PhotoTextOcrProgress) -> Unit) -> PhotoTextRecognitionOutcome,
    ): Boolean {
        val recognition = obtainOrRunOcrRecognition(epoch, recognizeFn) ?: return false
        val contentBlocks = recognition.mergedBlocks.filter { it.role == OcrTextRole.CONTENT }
        if (contentBlocks.isEmpty()) {
            phase =
                if (support.level == OcrScriptSupportLevel.PARTIAL) {
                    PhotoTextOverlayPhase.UnsupportedScript(support.unsupportedLanguages)
                } else {
                    PhotoTextOverlayPhase.NoTextFound
                }
            return false
        }

        val resolvedById =
            try {
                resolveBlocksFn(contentBlocks, targetLanguage, knownLanguage).associateBy {
                    it.tag.id
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                emptyMap()
            }
        if (epoch != runEpoch || !active) return false

        val expansionRatios = contentBlocks.associate { blk ->
            val target = resolvedById[blk.id]?.targetText ?: blk.text
            val ratio = target.length.toFloat() / blk.text.length.coerceAtLeast(1).toFloat()
            blk.id to max(1.0f, ratio)
        }
        val scenePlan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = recognition.mergedBlocks,
                expansionRatios = expansionRatios,
                backgroundStatsByBlockId = recognition.backgroundStatsByBlockId,
                viewportImageWidthPx = viewportImageWidthPx.coerceAtLeast(1f),
                viewportImageHeightPx = viewportImageHeightPx.coerceAtLeast(1f),
                objectTags = objectTags,
            )
        val translatedBlocks = buildTranslatedOcrBlocks(scenePlan, recognition, resolvedById)
        if (translatedBlocks.isEmpty()) {
            phase = PhotoTextOverlayPhase.NoTextFound
            return false
        }
        if (!commitPhotoQuota(translatedBlocks)) return true
        val existingSheetState = (phase as? PhotoTextOverlayPhase.Ready)?.sheetOpen
        phase =
            PhotoTextOverlayPhase.Ready(
                sceneMode = scenePlan.sceneMode,
                presentationMode = scenePlan.presentationMode,
                blocks = translatedBlocks,
                allMergedBlocks = recognition.mergedBlocks,
                sheetOpen =
                    existingSheetState
                        ?: (scenePlan.presentationMode == PhotoTextPresentationMode.SHEET),
            )
        return true
    }

    private suspend fun obtainOrRunOcrRecognition(
        epoch: Long,
        recognizeFn:
            suspend (onProgress: (PhotoTextOcrProgress) -> Unit) -> PhotoTextRecognitionOutcome,
    ): PhotoTextRecognitionOutcome.Ready? {
        cachedRecognition?.let {
            return it
        }
        phase = PhotoTextOverlayPhase.Recognizing
        val outcome =
            try {
                recognizeFn { progress ->
                    if (epoch != runEpoch || !active) return@recognizeFn
                    phase =
                        when (progress) {
                            PhotoTextOcrProgress.Scanning -> PhotoTextOverlayPhase.Recognizing
                            is PhotoTextOcrProgress.DownloadingModel ->
                                PhotoTextOverlayPhase.DownloadingModel(
                                    script = progress.script,
                                    progress = progress.progress,
                                )
                        }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                PhotoTextRecognitionOutcome.ModuleUnavailable
            }
        if (epoch != runEpoch || !active) return null
        return when (outcome) {
            is PhotoTextRecognitionOutcome.Ready -> {
                cachedRecognition = outcome
                outcome
            }
            is PhotoTextRecognitionOutcome.UnsupportedScript -> {
                phase = PhotoTextOverlayPhase.UnsupportedScript(outcome.unsupportedLanguages)
                null
            }
            is PhotoTextRecognitionOutcome.DownloadingInBackground -> {
                phase = PhotoTextOverlayPhase.DownloadingInBackground(outcome.script)
                null
            }
            PhotoTextRecognitionOutcome.ModuleUnavailable -> {
                phase = PhotoTextOverlayPhase.ModuleUnavailable
                null
            }
            PhotoTextRecognitionOutcome.NoTextFound -> {
                phase = PhotoTextOverlayPhase.NoTextFound
                null
            }
        }
    }

    private fun checkPreAnalysisGates(support: OcrLanguagePairSupport): Boolean {
        if (support.level == OcrScriptSupportLevel.UNSUPPORTED) {
            phase = PhotoTextOverlayPhase.UnsupportedScript(support.unsupportedLanguages)
            return false
        }
        return preflightPhotoQuota()
    }

    private fun buildTranslatedOcrBlocks(
        scenePlan: PhotoTextScenePlan,
        recognition: PhotoTextRecognitionOutcome.Ready,
        resolvedById: Map<String, ResolvedPhotoTag>,
    ): List<TranslatedOcrBlock> =
        scenePlan.contentBlocks.mapNotNull { blk ->
            val fit = scenePlan.fitsByBlockId[blk.id] ?: return@mapNotNull null
            val appearance = scenePlan.appearancesByBlockId[blk.id] ?: return@mapNotNull null
            val stats =
                recognition.backgroundStatsByBlockId[blk.id]
                    ?: PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(0))
            val resolved = resolvedById[blk.id]
            TranslatedOcrBlock(
                block = blk,
                sourceLanguage = resolved?.sourceLanguage ?: knownLanguage,
                targetText = resolved?.targetText ?: blk.text,
                knownText = resolved?.knownText ?: blk.text,
                readingText = resolved?.readingText,
                targetTranslated = resolved?.targetTranslated ?: false,
                knownTranslated = resolved?.knownTranslated ?: false,
                appearance = appearance,
                expansionFit = fit,
                backgroundStats = stats,
            )
        }

    fun openSheet() {
        val current = phase as? PhotoTextOverlayPhase.Ready ?: return
        phase = current.copy(sheetOpen = true)
    }

    fun dismissSheet() {
        val current = phase as? PhotoTextOverlayPhase.Ready ?: return
        phase = current.copy(sheetOpen = false)
    }

    fun onHoldRevealStart(blockId: String? = null) {
        if (!holdingOriginal) {
            quota?.recordExemptInteraction(
                ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE,
                quotaItemId,
            )
        }
        holdingOriginal = true
        holdingBlockId = blockId
    }

    fun onHoldRevealEnd() {
        holdingOriginal = false
        holdingBlockId = null
    }

    fun onTapBlock(blockId: String) {
        peekingBlockId = if (peekingBlockId == blockId) null else blockId
    }

    fun onDismissPeek() {
        peekingBlockId = null
    }

    fun onToggleReading(blockId: String) {
        quota?.recordExemptInteraction(
            ImmersionInteractionEvent.SCRIPT_ROMANIZATION_TOGGLE,
            quotaItemId,
        )
        showReadingIds =
            if (blockId in showReadingIds) showReadingIds - blockId else showReadingIds + blockId
    }

    fun onDismissStatus() {
        statusDismissed = true
        if (phase !is PhotoTextOverlayPhase.Ready) {
            deactivate()
        }
    }

    fun onSpeakBlock(item: TranslatedOcrBlock) {
        val speech = speechClient ?: return
        if (!item.isSpeakableInTarget(targetLanguage)) return
        quota?.recordExemptInteraction(ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP, quotaItemId)
        val key = blockSpeechKey(item.block.id)
        if (speech.activeMessage == key) {
            speech.stop()
            return
        }
        stopAutoplayIfNeeded()
        speech.showMutedVolumeControl()
        speech.toggle(key, listOf(SpeechSpan(item.targetText, targetLanguage)))
    }

    fun onSpeakAll(blocks: List<TranslatedOcrBlock>) {
        val speech = speechClient ?: return
        quota?.recordExemptInteraction(ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP, quotaItemId)
        val key = fullSheetSpeechKey()
        if (speech.activeMessage == key) {
            speech.stop()
            return
        }
        val spans =
            blocks
                .filter { it.isSpeakableInTarget(targetLanguage) && it.targetText.isNotBlank() }
                .map { SpeechSpan(it.targetText, targetLanguage) }
        if (spans.isEmpty()) return
        stopAutoplayIfNeeded()
        speech.showMutedVolumeControl()
        speech.toggle(key, spans)
    }

    fun stopTextSpeech() {
        val speech = speechClient ?: return
        if (speech.activeMessage?.startsWith(speechPrefix()) == true) {
            speech.stop()
        }
    }

    private fun stopAutoplayIfNeeded() {
        val autoplay = audio ?: return
        if (autoplay.enabled || autoplay.manualMessage != null) {
            autoplay.stopPlayback()
        }
    }
}

@Composable
internal fun rememberPhotoTextOverlayController(
    attachmentId: String,
    targetLanguage: String,
    knownLanguage: String,
    translation: ConversationTranslation?,
    audio: ConversationAutoplay?,
): PhotoTextOverlayController {
    val app = LocalContext.current.applicationContext
    val quota = LocalImmersionQuotaController.current ?: translation?.quota
    return remember(attachmentId, targetLanguage, knownLanguage, translation, audio, quota) {
        PhotoTextOverlayController(
            attachmentId = attachmentId,
            targetLanguage = targetLanguage,
            knownLanguage = knownLanguage,
            translation = translation,
            audio = audio,
            quota = quota,
            resolveBlocksFn = { blocks, target, known ->
                PhotoTagImmersion.resolve(
                    context = app,
                    tags = blocks.map { it.toPhotoVisionTag() },
                    targetLanguage = target,
                    knownLanguage = known,
                    translator = translation?.translator,
                )
            },
        )
    }
}
