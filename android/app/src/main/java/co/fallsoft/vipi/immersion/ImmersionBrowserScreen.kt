package co.fallsoft.vipi.immersion

import android.view.View
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.quota.QuotaEvaluationOutcome
import co.fallsoft.vipi.speech.ConversationSpeech
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalImmersionBrowserOpener = staticCompositionLocalOf<((String) -> Unit)?> { null }

private const val BROWSER_SPEECH_ID = "vipi-immersion-browser-visible"
private const val READER_EXTRACT_TIMEOUT_MS = 4_000L
private const val READER_NOTICE_DURATION_MS = 3_800L

private fun Color.toCssHex(): String = "#%06X".format(Locale.ROOT, toArgb() and 0xFFFFFF)

private fun kotlinx.coroutines.CoroutineScope.launchReaderTimeout(
    previous: Job?,
    stillPending: () -> Boolean,
    onTimeout: () -> Unit,
): Job {
    previous?.cancel()
    return launch {
        delay(READER_EXTRACT_TIMEOUT_MS)
        if (stillPending()) onTimeout()
    }
}

private fun shouldShowReaderLoadFailedNotice(
    requestedByUser: Boolean,
    pendingAfterReady: Boolean,
    pendingRequestId: String?,
    mode: BrowserImmersionMode,
): Boolean =
    requestedByUser &&
        (pendingAfterReady || pendingRequestId != null || mode == BrowserImmersionMode.READER)

private fun resolveBrowserDisplayTitle(
    showingReader: Boolean,
    readerArticleTitle: String?,
    readerTranslatedTitle: String?,
    revealed: Boolean,
    pageTitle: String,
): String =
    when {
        showingReader && !(readerTranslatedTitle ?: readerArticleTitle).isNullOrBlank() ->
            (if (revealed) readerArticleTitle else readerTranslatedTitle ?: readerArticleTitle)
                .orEmpty()
        pageTitle.isNotBlank() -> pageTitle
        else -> ""
    }

private fun resolveReaderProgress(
    showingReader: Boolean,
    readerTranslating: Boolean,
    paragraphs: List<TranslatedReaderParagraph>,
): Float? {
    if (!showingReader || !readerTranslating || paragraphs.isEmpty()) return null
    val done = paragraphs.count { it.status != ReaderParagraphStatus.PENDING }
    return done.toFloat() / paragraphs.size.toFloat()
}

private fun seedReaderParagraphs(
    article: ReaderArticle,
    cached: (String) -> String?,
): List<TranslatedReaderParagraph> =
    article.paragraphs.map { p ->
        val translated = cached(p.text)
        if (translated != null) {
            TranslatedReaderParagraph(p, translated, ReaderParagraphStatus.TRANSLATED)
        } else {
            TranslatedReaderParagraph(p, null, ReaderParagraphStatus.PENDING)
        }
    }

internal fun wrapDynamicWebViewCallbacks(
    current: () -> ImmersionWebViewCallbacks
): ImmersionWebViewCallbacks =
    object : ImmersionWebViewCallbacks {
        override fun onProgress(value: Int) = current().onProgress(value)

        override fun onTitle(title: String) = current().onTitle(title)

        override fun onNavigateHttps(url: String) = current().onNavigateHttps(url)

        override fun onOpenExternalHttp(url: String) = current().onOpenExternalHttp(url)

        override fun onOpenSchemeUri(url: String) = current().onOpenSchemeUri(url)

        override fun onPageFinishedHttps(webView: WebView, url: String) =
            current().onPageFinishedHttps(webView, url)

        override fun onLoadFailed() = current().onLoadFailed()
    }

private fun buildImmersionWebViewCallbacks(
    onProgress: (Int) -> Unit,
    onTitle: (String) -> Unit,
    onNavigateHttps: (String) -> Unit,
    onOpenExternalHttp: (String) -> Unit,
    onOpenSchemeUri: (String) -> Unit,
    onPageFinishedHttps: (WebView, String) -> Unit,
    onLoadFailed: () -> Unit,
): ImmersionWebViewCallbacks =
    object : ImmersionWebViewCallbacks {
        override fun onProgress(value: Int) = onProgress(value)

        override fun onTitle(title: String) = onTitle(title)

        override fun onNavigateHttps(url: String) = onNavigateHttps(url)

        override fun onOpenExternalHttp(url: String) = onOpenExternalHttp(url)

        override fun onOpenSchemeUri(url: String) = onOpenSchemeUri(url)

        override fun onPageFinishedHttps(webView: WebView, url: String) =
            onPageFinishedHttps(webView, url)

        override fun onLoadFailed() = onLoadFailed()
    }

internal class BrowserPageQuotaGate(private val controller: ImmersionQuotaController?) {
    var pausedPageId by mutableStateOf<String?>(null)
        private set

    fun preflightPage(
        url: String,
        mode: BrowserImmersionMode,
        modelNotReady: Boolean,
    ): Boolean {
        val quota = controller ?: return true
        if (mode == BrowserImmersionMode.OFF) {
            pausedPageId = null
            return true
        }
        val pageId = ImmersionQuotaController.browserPageItemId(url)
        if (modelNotReady) {
            quota.recordExemptInteraction(ImmersionInteractionEvent.MISSING_OFFLINE_MODEL, pageId)
            pausedPageId = null
            return true
        }
        val decision =
            quota.preflightCountableImmersion(
                itemId = pageId,
                event = ImmersionInteractionEvent.BROWSER_PAGE_IMMERSION,
                isExplicitUserIntent = true,
            )
        val blocked =
            decision.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                decision.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT
        pausedPageId = if (blocked) pageId else null
        return !blocked
    }

    fun commitTranslatedPage(url: String, anyTranslated: Boolean): Boolean {
        val quota = controller ?: return true
        val pageId = ImmersionQuotaController.browserPageItemId(url)
        if (!anyTranslated) {
            quota.releaseCountableReservation(pageId)
            return true
        }
        val decision =
            quota.commitCountableImmersion(
                itemId = pageId,
                event = ImmersionInteractionEvent.BROWSER_PAGE_IMMERSION,
                isExplicitUserIntent = true,
            )
        val paused =
            decision.outcome == QuotaEvaluationOutcome.SILENT_PAUSE ||
                decision.outcome == QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT
        if (paused) {
            pausedPageId = pageId
        }
        return !paused
    }

    fun releasePageReservation(url: String) {
        controller?.releaseCountableReservation(ImmersionQuotaController.browserPageItemId(url))
    }

    fun recordAudioTap(url: String) {
        controller?.recordExemptInteraction(
            ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP,
            ImmersionQuotaController.browserPageItemId(url),
        )
    }

    fun recordHoldReveal(url: String) {
        controller?.recordExemptInteraction(
            ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE,
            ImmersionQuotaController.browserPageItemId(url),
        )
    }

    fun clearOnUnlock(): Boolean {
        val wasPaused = pausedPageId != null
        pausedPageId = null
        return wasPaused
    }

    fun openCheckoutForPaused() {
        val pageId = pausedPageId ?: return
        controller?.onExplicitIntentOnPaused(pageId, bypassPauseWaveSuppression = true)
    }

    fun recordModelNotReady(url: String) {
        controller?.recordExemptInteraction(
            ImmersionInteractionEvent.MISSING_OFFLINE_MODEL,
            ImmersionQuotaController.browserPageItemId(url),
        )
    }

    fun applyReaderUpdate(
        article: ReaderArticle,
        update: ReaderTranslationUpdate,
        onModelNotReady: () -> Unit,
        onTitleReady: (String) -> Unit,
        onParagraphReady: (Int, TranslatedReaderParagraph) -> Unit,
    ): Boolean =
        when (update) {
            ReaderTranslationUpdate.ModelNotReady -> {
                onModelNotReady()
                recordModelNotReady(article.url)
                true
            }
            is ReaderTranslationUpdate.TitleReady -> {
                if (commitTranslatedPage(article.url, update.translatedTitle != article.title)) {
                    onTitleReady(update.translatedTitle)
                    true
                } else false
            }
            is ReaderTranslationUpdate.ParagraphReady -> {
                val changed =
                    update.paragraph.status == ReaderParagraphStatus.TRANSLATED &&
                        update.paragraph.translatedText != update.paragraph.paragraph.text
                if (commitTranslatedPage(article.url, changed)) {
                    onParagraphReady(update.index, update.paragraph)
                    true
                } else false
            }
        }

    fun recordShallowBatchResult(url: String, result: BrowserTranslationBatchResult): Boolean =
        if (result.modelNotReady) {
            recordModelNotReady(url)
            true
        } else {
            commitTranslatedPage(url, result.segments.any { it.highlights.isNotEmpty() })
        }

    fun recordHoldRevealIfStarting(url: String, revealed: Boolean, wasRevealed: Boolean) {
        if (revealed && !wasRevealed) recordHoldReveal(url)
    }

    fun shouldShowSubtlePausedChip(): Boolean =
        pausedPageId != null && controller?.checkoutDismissedInPauseWave == true
}

@Composable
private fun BrowserQuotaUnlockEffect(
    quotaController: ImmersionQuotaController?,
    pageQuotaGate: BrowserPageQuotaGate,
    mode: BrowserImmersionMode,
    bridgeReady: Boolean,
    readerArticle: ReaderArticle?,
    onStartReader: (ReaderArticle) -> Unit,
    onApplyShallow: () -> Unit,
) {
    LaunchedEffect(quotaController?.quotaRevision) {
        val pausedId = pageQuotaGate.pausedPageId
        val unpaused =
            quotaController?.hasUnlimitedImmersion == true ||
                (pausedId != null && quotaController?.isItemCountedInWindow(pausedId) == true)
        if (unpaused && pageQuotaGate.clearOnUnlock()) {
            if (mode == BrowserImmersionMode.READER && readerArticle != null) {
                onStartReader(readerArticle)
            } else if (bridgeReady && mode == BrowserImmersionMode.SHALLOW) {
                onApplyShallow()
            }
        }
    }
}

private fun launchReaderTranslationJob(
    scope: kotlinx.coroutines.CoroutineScope,
    article: ReaderArticle,
    browserTranslator: ImmersionBrowserTranslator,
    pageQuotaGate: BrowserPageQuotaGate,
    onModelNotReady: () -> Unit,
    onTitleReady: (String) -> Unit,
    onParagraphReady: (Int, TranslatedReaderParagraph) -> Unit,
    onFinished: () -> Unit,
): Job = scope.launch {
    try {
        browserTranslator.translateReaderArticle(article).collect { update ->
            val allowed =
                pageQuotaGate.applyReaderUpdate(
                    article = article,
                    update = update,
                    onModelNotReady = onModelNotReady,
                    onTitleReady = onTitleReady,
                    onParagraphReady = onParagraphReady,
                )
            if (!allowed) {
                throw CancellationException("Reader paused by quota")
            }
        }
    } catch (cancelled: CancellationException) {
        if (
            pageQuotaGate.pausedPageId == null &&
                quotaOccupiedByThisPage(article.url, pageQuotaGate)
        ) {
            pageQuotaGate.releasePageReservation(article.url)
        }
        throw cancelled
    } catch (_: Exception) {
        pageQuotaGate.releasePageReservation(article.url)
    } finally {
        onFinished()
    }
}

@Composable
private fun BrowserNoticeBannerSlot(
    modelNotReady: Boolean,
    targetLanguage: String,
    palette: co.fallsoft.vipi.ui.VipiPalette,
    pageQuotaGate: BrowserPageQuotaGate,
) {
    if (modelNotReady) {
        BrowserModelNotReadyBanner(targetLanguage = targetLanguage, palette = palette)
    } else if (pageQuotaGate.shouldShowSubtlePausedChip()) {
        QuotaPausedBubbleChip(
            itemId = pageQuotaGate.pausedPageId.orEmpty(),
            onClick = pageQuotaGate::openCheckoutForPaused,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

private fun quotaOccupiedByThisPage(url: String, gate: BrowserPageQuotaGate): Boolean =
    gate.pausedPageId != ImmersionQuotaController.browserPageItemId(url)

private suspend fun processShallowDomBatch(
    browserTranslator: ImmersionBrowserTranslator,
    inbound: BrowserBridgeInbound.TranslateBatch,
    currentUrl: String,
    pageQuotaGate: BrowserPageQuotaGate,
    shallowTranslatedSegments: LinkedHashMap<String, BrowserTranslatedSegment>,
    bridge: ImmersionBrowserBridge,
    stillActive: () -> Boolean,
    onModelNotReady: (Boolean) -> Unit,
) {
    val bounded = inbound.segments.take(ImmersionBrowserBridge.MAX_TRANSLATE_BATCH_SEGMENTS)
    val result = browserTranslator.translateLiveDomBatch(bounded, BrowserLiveDomMode.SHALLOW)
    if (!stillActive()) {
        pageQuotaGate.releasePageReservation(currentUrl)
        return
    }
    onModelNotReady(result.modelNotReady)
    if (!pageQuotaGate.recordShallowBatchResult(currentUrl, result)) {
        shallowTranslatedSegments.clear()
        return
    }
    for (segment in result.segments) {
        if (segment.highlights.isNotEmpty()) {
            shallowTranslatedSegments[segment.id] = segment
            if (shallowTranslatedSegments.size > 512) {
                shallowTranslatedSegments.keys.firstOrNull()?.let(shallowTranslatedSegments::remove)
            }
        } else {
            shallowTranslatedSegments.remove(segment.id)
        }
    }
    bridge.sendJson(
        ImmersionBrowserJson.buildTranslationsMessage(
            batchId = inbound.batchId,
            mode = BrowserLiveDomMode.SHALLOW,
            results = result.segments,
        )
    )
}

@Composable
internal fun ImmersionBrowserHost(
    sourceLanguage: String,
    targetLanguage: String,
    translation: ConversationTranslation?,
    speech: ConversationSpeech?,
    content: @Composable () -> Unit,
) {
    var activeUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val opener: (String) -> Unit = { url ->
        when {
            ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url) -> {
                speech?.stop()
                activeUrl = url
            }
            ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(url) -> {
                openInExternalBrowser(context, url)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalImmersionBrowserOpener provides opener) { content() }
        activeUrl?.let { url ->
            ImmersionBrowserSheet(
                initialUrl = url,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                initialMode = BrowserImmersionMode.SHALLOW,
                translation = translation,
                speech = speech,
                onClose = {
                    speech?.stop()
                    activeUrl = null
                },
            )
        }
    }
}

@Composable
internal fun ImmersionBrowserSheet(
    initialUrl: String,
    sourceLanguage: String,
    targetLanguage: String,
    initialMode: BrowserImmersionMode = BrowserImmersionMode.SHALLOW,
    translation: ConversationTranslation?,
    speech: ConversationSpeech?,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val scope = rememberCoroutineScope()
    val readerListState = rememberLazyListState()
    val quotaController = LocalImmersionQuotaController.current ?: translation?.quota
    val pageQuotaGate = remember(quotaController) { BrowserPageQuotaGate(quotaController) }

    val cssPalette =
        remember(palette) {
            BrowserPaletteColors(
                practiceFillHex = palette.practiceFill.toCssHex(),
                practiceInkHex = palette.practiceInk.toCssHex(),
                highlightBorderHex = palette.focus.toCssHex(),
            )
        }

    var currentUrl by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var pageTitle by rememberSaveable(initialUrl) { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(initialMode) }
    var bridgeReady by remember { mutableStateOf(false) }
    var pageSessionId by remember { mutableIntStateOf(0) }
    var modelNotReady by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    var readerArticle by remember { mutableStateOf<ReaderArticle?>(null) }
    var readerTranslatedTitle by remember { mutableStateOf<String?>(null) }
    var readerParagraphs by remember {
        mutableStateOf<List<TranslatedReaderParagraph>>(emptyList())
    }
    var readerExtracting by remember { mutableStateOf(false) }
    var readerTranslating by remember { mutableStateOf(false) }
    var readerTouchRevealed by remember { mutableStateOf(false) }
    var readerA11yRevealed by remember { mutableStateOf(false) }
    var readerStatusNotice by remember { mutableStateOf<String?>(null) }
    var pendingReaderRequestId by remember { mutableStateOf<String?>(null) }
    var pendingReaderRequestedByUser by remember { mutableStateOf(false) }
    var pendingReaderAfterReady by remember {
        mutableStateOf(initialMode == BrowserImmersionMode.READER)
    }
    var pendingSpeechRequestId by remember { mutableStateOf<String?>(null) }
    var readerTranslateJob by remember { mutableStateOf<Job?>(null) }
    var readerTimeoutJob by remember { mutableStateOf<Job?>(null) }
    val shallowTranslatedSegments = remember { LinkedHashMap<String, BrowserTranslatedSegment>() }
    val translateBatchChannel = remember {
        Channel<Pair<Int, BrowserBridgeInbound.TranslateBatch>>(
            capacity = 4,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    }

    val readerUnavailableText = stringResource(R.string.browser_reader_unavailable)
    val fallbackTranslator =
        remember(translation, context) {
            if (translation == null) HybridLocalTranslation(context.applicationContext) else null
        }
    DisposableEffect(fallbackTranslator) { onDispose { fallbackTranslator?.close() } }
    val fallbackLanguageIdentifier =
        remember(translation) {
            if (translation == null) NativeMessageTranslationLanguage() else null
        }
    DisposableEffect(fallbackLanguageIdentifier) {
        onDispose { fallbackLanguageIdentifier?.close() }
    }
    val browserTranslator =
        remember(
            sourceLanguage,
            targetLanguage,
            translation,
            fallbackTranslator,
            fallbackLanguageIdentifier,
        ) {
            ImmersionBrowserTranslator(
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                translator = translation?.translator ?: requireNotNull(fallbackTranslator),
                vocabulary = translation?.vocabulary,
                languageIdentifier = translation?.language ?: fallbackLanguageIdentifier,
            )
        }
    val domScript = remember(context) { ImmersionBrowserBridge.loadDomScript(context) }

    fun cancelReaderWork() {
        readerTranslateJob?.cancel()
        readerTranslateJob = null
        readerTimeoutJob?.cancel()
        readerTimeoutJob = null
        readerExtracting = false
        readerTranslating = false
        pendingReaderRequestId = null
        pendingReaderAfterReady = false
    }

    fun resetReaderForNavigation() {
        cancelReaderWork()
        pendingSpeechRequestId = null
        shallowTranslatedSegments.clear()
        readerArticle = null
        readerTranslatedTitle = null
        readerParagraphs = emptyList()
        readerTouchRevealed = false
        readerA11yRevealed = false
        readerStatusNotice = null
        bridgeReady = false
    }

    fun startReaderTranslation(article: ReaderArticle) {
        if (!pageQuotaGate.preflightPage(article.url, BrowserImmersionMode.READER, modelNotReady)) {
            readerTranslating = false
            return
        }
        readerTranslateJob?.cancel()
        readerTranslatedTitle = browserTranslator.cachedReaderTranslation(article.title)
        val seeded = seedReaderParagraphs(article, browserTranslator::cachedReaderTranslation)
        readerParagraphs = seeded
        readerTouchRevealed = false
        readerA11yRevealed = false
        readerTranslating = seeded.any { it.status == ReaderParagraphStatus.PENDING }
        readerTranslateJob =
            launchReaderTranslationJob(
                scope = scope,
                article = article,
                browserTranslator = browserTranslator,
                pageQuotaGate = pageQuotaGate,
                onModelNotReady = {
                    modelNotReady = true
                    readerTranslating = false
                },
                onTitleReady = { readerTranslatedTitle = it },
                onParagraphReady = { index, paragraph ->
                    val current = readerParagraphs
                    if (index in current.indices) {
                        readerParagraphs = current.toMutableList().apply { this[index] = paragraph }
                    }
                },
                onFinished = { readerTranslating = false },
            )
    }

    lateinit var bridge: ImmersionBrowserBridge

    fun applyLiveWebViewMode(liveMode: BrowserLiveDomMode) {
        bridge.sendJson(
            ImmersionBrowserJson.buildSetModeMessage(
                mode = liveMode,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                palette = cssPalette,
            )
        )
    }

    fun dispatchExtractReader(requestedByUser: Boolean) {
        if (loadFailed || !ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(currentUrl)) {
            cancelReaderWork()
            mode = BrowserImmersionMode.SHALLOW
            if (requestedByUser) readerStatusNotice = readerUnavailableText
            return
        }
        if (!bridgeReady) {
            pendingReaderAfterReady = true
            pendingReaderRequestedByUser = requestedByUser
            pendingReaderRequestId = null
            readerExtracting = true
            readerTimeoutJob =
                scope.launchReaderTimeout(
                    previous = readerTimeoutJob,
                    stillPending = { pendingReaderAfterReady && !bridgeReady },
                    onTimeout = {
                        pendingReaderAfterReady = false
                        readerExtracting = false
                        mode = BrowserImmersionMode.SHALLOW
                        if (requestedByUser) readerStatusNotice = readerUnavailableText
                    },
                )
            return
        }
        val reqId = UUID.randomUUID().toString()
        pendingReaderRequestId = reqId
        pendingReaderRequestedByUser = requestedByUser
        pendingReaderAfterReady = false
        readerExtracting = true
        readerTimeoutJob =
            scope.launchReaderTimeout(
                previous = readerTimeoutJob,
                stillPending = { pendingReaderRequestId == reqId },
                onTimeout = {
                    pendingReaderRequestId = null
                    readerExtracting = false
                    mode = BrowserImmersionMode.SHALLOW
                    applyLiveWebViewMode(BrowserLiveDomMode.SHALLOW)
                    if (requestedByUser) readerStatusNotice = readerUnavailableText
                },
            )
        bridge.sendJson(ImmersionBrowserJson.buildExtractReaderMessage(reqId))
    }

    fun selectMode(targetMode: BrowserImmersionMode) {
        speech?.stop()
        readerStatusNotice = null
        when (targetMode) {
            BrowserImmersionMode.OFF -> {
                cancelReaderWork()
                mode = BrowserImmersionMode.OFF
                applyLiveWebViewMode(BrowserLiveDomMode.OFF)
            }
            BrowserImmersionMode.SHALLOW -> {
                cancelReaderWork()
                mode = BrowserImmersionMode.SHALLOW
                applyLiveWebViewMode(BrowserLiveDomMode.SHALLOW)
            }
            BrowserImmersionMode.READER -> {
                val existing = readerArticle
                if (existing != null && existing.canDisplayReader && existing.url == currentUrl) {
                    mode = BrowserImmersionMode.READER
                    val needsWork =
                        readerParagraphs.isEmpty() ||
                            readerParagraphs.any { it.status == ReaderParagraphStatus.PENDING }
                    if (needsWork) startReaderTranslation(existing)
                } else {
                    dispatchExtractReader(requestedByUser = true)
                }
            }
        }
    }

    val inboundHandler by
        rememberUpdatedState<(BrowserBridgeInbound) -> Unit> { inbound ->
            when (inbound) {
                is BrowserBridgeInbound.Ready -> {
                    bridgeReady = true
                    if (pendingReaderAfterReady) {
                        dispatchExtractReader(requestedByUser = pendingReaderRequestedByUser)
                    }
                }
                is BrowserBridgeInbound.RevealChanged -> Unit
                is BrowserBridgeInbound.TranslateBatch -> {
                    if (
                        mode != BrowserImmersionMode.SHALLOW ||
                            inbound.mode != BrowserLiveDomMode.SHALLOW
                    ) {
                        return@rememberUpdatedState
                    }
                    translateBatchChannel.trySend(pageSessionId to inbound)
                }
                is BrowserBridgeInbound.SpeechText -> {
                    val expectedRequestId = pendingSpeechRequestId
                    if (expectedRequestId == null || inbound.requestId != expectedRequestId) {
                        return@rememberUpdatedState
                    }
                    pendingSpeechRequestId = null
                    val spoken =
                        ImmersionBrowserSpeechExtractor.extractLiveDomSpeech(
                            mode = mode,
                            visibleDomText = inbound.text,
                            translatedSegments = shallowTranslatedSegments.values.toList(),
                            sourceLanguage = sourceLanguage,
                            targetLanguage = targetLanguage,
                            maxChars = 1_500,
                        )
                    if (
                        spoken.isNotEmpty() &&
                            speech != null &&
                            speech.state != SpeechState.UNAVAILABLE
                    ) {
                        speech.showMutedVolumeControl()
                        speech.toggle(
                            BROWSER_SPEECH_ID,
                            listOf(SpeechSpan(spoken, targetLanguage)),
                        )
                    }
                }
                is BrowserBridgeInbound.ReaderArticleResult -> {
                    if (inbound.requestId != pendingReaderRequestId) return@rememberUpdatedState
                    pendingReaderRequestId = null
                    readerTimeoutJob?.cancel()
                    readerTimeoutJob = null
                    readerExtracting = false
                    when (
                        val outcome =
                            ImmersionBrowserReaderPolicy.resolveExtraction(
                                article = inbound.article,
                                requestedByUser = pendingReaderRequestedByUser,
                            )
                    ) {
                        is ReaderExtractionOutcome.ShowReader -> {
                            readerArticle = outcome.article
                            mode = BrowserImmersionMode.READER
                            startReaderTranslation(outcome.article)
                        }
                        is ReaderExtractionOutcome.FallbackToShallow -> {
                            mode = BrowserImmersionMode.SHALLOW
                            applyLiveWebViewMode(BrowserLiveDomMode.SHALLOW)
                            if (outcome.showNotice) readerStatusNotice = readerUnavailableText
                        }
                    }
                }
            }
        }

    bridge = remember(domScript) { ImmersionBrowserBridge(domScript) { inboundHandler(it) } }

    LaunchedEffect(browserTranslator, bridge) {
        for ((capturedSession, inbound) in translateBatchChannel) {
            if (capturedSession != pageSessionId || mode != BrowserImmersionMode.SHALLOW) continue
            if (!pageQuotaGate.preflightPage(currentUrl, mode, modelNotReady)) continue
            try {
                processShallowDomBatch(
                    browserTranslator = browserTranslator,
                    inbound = inbound,
                    currentUrl = currentUrl,
                    pageQuotaGate = pageQuotaGate,
                    shallowTranslatedSegments = shallowTranslatedSegments,
                    bridge = bridge,
                    stillActive = {
                        capturedSession == pageSessionId && mode == BrowserImmersionMode.SHALLOW
                    },
                    onModelNotReady = { modelNotReady = it },
                )
            } catch (cancelled: CancellationException) {
                pageQuotaGate.releasePageReservation(currentUrl)
                throw cancelled
            } catch (_: Exception) {
                pageQuotaGate.releasePageReservation(currentUrl)
                // Keep original page text untouched on bridge/translator failure.
            }
        }
    }

    LaunchedEffect(initialUrl) {
        if (!ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(initialUrl)) {
            cancelReaderWork()
            mode = BrowserImmersionMode.SHALLOW
        }
    }

    BrowserQuotaUnlockEffect(
        quotaController = quotaController,
        pageQuotaGate = pageQuotaGate,
        mode = mode,
        bridgeReady = bridgeReady,
        readerArticle = readerArticle,
        onStartReader = ::startReaderTranslation,
        onApplyShallow = { applyLiveWebViewMode(BrowserLiveDomMode.SHALLOW) },
    )

    LaunchedEffect(readerStatusNotice) {
        if (readerStatusNotice != null) {
            delay(READER_NOTICE_DURATION_MS)
            readerStatusNotice = null
        }
    }

    fun closeBrowser() {
        cancelReaderWork()
        speech?.stop()
        onClose()
    }

    fun openExternalEscape() {
        cancelReaderWork()
        speech?.stop()
        openInExternalBrowser(context, currentUrl)
        onClose()
    }

    fun handleSpeakerClick() {
        if (speech == null || speech.state == SpeechState.UNAVAILABLE) return
        if (speech.activeMessage == BROWSER_SPEECH_ID) {
            speech.stop()
            return
        }
        pageQuotaGate.recordAudioTap(currentUrl)
        val activeArticle = readerArticle
        if (mode == BrowserImmersionMode.READER && activeArticle != null) {
            val firstIdx = readerListState.firstVisibleItemIndex
            val spoken =
                ImmersionBrowserSpeechExtractor.extractDeepReaderSpeech(
                    title = activeArticle.title,
                    translatedTitle = readerTranslatedTitle,
                    paragraphs = readerParagraphs,
                    startParagraphIndex = (firstIdx - 1).coerceAtLeast(0),
                    includeTitle = firstIdx == 0,
                    sourceLanguage = sourceLanguage,
                    targetLanguage = targetLanguage,
                )
            if (spoken.isNotEmpty()) {
                speech.showMutedVolumeControl()
                speech.toggle(BROWSER_SPEECH_ID, listOf(SpeechSpan(spoken, targetLanguage)))
            }
        } else {
            val reqId = UUID.randomUUID().toString()
            pendingSpeechRequestId = reqId
            bridge.sendJson(ImmersionBrowserJson.buildSpeechRequestMessage(reqId))
        }
    }

    BackHandler {
        val wv = webViewRef
        if (mode != BrowserImmersionMode.READER && wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            closeBrowser()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            translateBatchChannel.close()
            cancelReaderWork()
            pendingSpeechRequestId = null
            bridge.detach()
            webViewRef?.let(::destroyImmersionWebView)
            webViewRef = null
        }
    }

    val showingReader = mode == BrowserImmersionMode.READER && readerArticle != null
    val displayTitle =
        resolveBrowserDisplayTitle(
            showingReader = showingReader,
            readerArticleTitle = readerArticle?.title,
            readerTranslatedTitle = readerTranslatedTitle,
            revealed = readerTouchRevealed || readerA11yRevealed,
            pageTitle = pageTitle,
        )
    val readerProgress =
        resolveReaderProgress(
            showingReader = showingReader,
            readerTranslating = readerTranslating,
            paragraphs = readerParagraphs,
        )

    val webCallbacks by
        rememberUpdatedState(
            buildImmersionWebViewCallbacks(
                onProgress = { progress = it },
                onTitle = { pageTitle = it },
                onNavigateHttps = { url ->
                    currentUrl = url
                    pageTitle = ""
                    speech?.stop()
                    resetReaderForNavigation()
                    if (mode == BrowserImmersionMode.READER) mode = BrowserImmersionMode.SHALLOW
                },
                onOpenExternalHttp = { openInExternalBrowser(context, it) },
                onOpenSchemeUri = { runCatching { uriHandler.openUri(it) } },
                onPageFinishedHttps = { webView, url ->
                    currentUrl = url
                    loadFailed = false
                    pageSessionId++
                    bridgeReady = false
                    if (readerArticle?.url != url) {
                        readerArticle = null
                        readerParagraphs = emptyList()
                        readerTranslatedTitle = null
                    }
                    bridge.attachToPage(
                        webView = webView,
                        pageUrl = url,
                        liveDomMode = mode.toLiveDomMode(),
                        sourceLanguage = sourceLanguage,
                        targetLanguage = targetLanguage,
                        palette = cssPalette,
                    )
                },
                onLoadFailed = {
                    loadFailed = true
                    val showNotice =
                        shouldShowReaderLoadFailedNotice(
                            requestedByUser = pendingReaderRequestedByUser,
                            pendingAfterReady = pendingReaderAfterReady,
                            pendingRequestId = pendingReaderRequestId,
                            mode = mode,
                        )
                    cancelReaderWork()
                    if (mode == BrowserImmersionMode.READER) mode = BrowserImmersionMode.SHALLOW
                    if (showNotice) readerStatusNotice = readerUnavailableText
                },
            )
        )

    Surface(
        modifier = Modifier.fillMaxSize().testTag("immersion-browser-sheet"),
        color = palette.canvas,
    ) {
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
        ) {
            BrowserChromeBar(
                title = displayTitle,
                host = ImmersionBrowserUrlPolicy.displayHost(currentUrl),
                mode = mode,
                readerExtracting = readerExtracting,
                speaking = speech?.activeMessage == BROWSER_SPEECH_ID,
                speechEnabled = speech != null && speech.state != SpeechState.UNAVAILABLE,
                palette = palette,
                onClose = ::closeBrowser,
                onSelectMode = ::selectMode,
                onToggleSpeech = ::handleSpeakerClick,
                onOpenExternal = ::openExternalEscape,
            )

            BrowserProgressDivider(
                readerExtracting = readerExtracting,
                readerProgress = readerProgress,
                showingReader = showingReader,
                webProgress = progress,
                palette = palette,
            )

            BrowserNoticeBannerSlot(modelNotReady, targetLanguage, palette, pageQuotaGate)

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(initialUrl)) {
                    BrowserFallbackNotice(
                        message = stringResource(R.string.browser_invalid_url),
                        onOpenExternal = ::openExternalEscape,
                    )
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val proxy = wrapDynamicWebViewCallbacks { webCallbacks }
                            createImmersionWebView(
                                    context = ctx,
                                    initialUrl = initialUrl,
                                    callbacks = proxy,
                                    bridge = bridge,
                                )
                                .also { webViewRef = it }
                        },
                        update = { webView ->
                            webView.visibility = if (showingReader) View.INVISIBLE else View.VISIBLE
                            webView.importantForAccessibility =
                                if (showingReader)
                                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        },
                    )

                    val activeArticle = readerArticle
                    if (showingReader && activeArticle != null) {
                        ImmersionReaderView(
                            article = activeArticle,
                            translatedTitle = readerTranslatedTitle,
                            paragraphs = readerParagraphs,
                            listState = readerListState,
                            revealed = readerTouchRevealed,
                            accessibilityRevealed = readerA11yRevealed,
                            onTouchRevealedChange = {
                                pageQuotaGate.recordHoldRevealIfStarting(
                                    activeArticle.url,
                                    it,
                                    readerTouchRevealed,
                                )
                                readerTouchRevealed = it
                            },
                            onAccessibilityRevealedChange = { readerA11yRevealed = it },
                            targetLanguage = targetLanguage,
                        )
                    }

                    if (loadFailed && !showingReader) {
                        BrowserFallbackNotice(
                            message = stringResource(R.string.browser_load_failed),
                            onOpenExternal = ::openExternalEscape,
                        )
                    }

                    BrowserReaderFallbackChip(
                        notice = readerStatusNotice,
                        motionEnabled = motionEnabled,
                        palette = palette,
                        onDismiss = { readerStatusNotice = null },
                    )
                }
            }
        }
    }
}
