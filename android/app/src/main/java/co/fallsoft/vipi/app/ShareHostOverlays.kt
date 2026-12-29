package co.fallsoft.vipi.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.format.Formatter
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.immersion.BrowserImmersionMode
import co.fallsoft.vipi.immersion.GrammarCatalog
import co.fallsoft.vipi.immersion.GrammarLanguageDetection
import co.fallsoft.vipi.immersion.GrammarOverlayHost
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.ImmersionBrowserSheet
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import co.fallsoft.vipi.immersion.NativeMessageTranslationLanguage
import co.fallsoft.vipi.immersion.PhotoTextHeaderToggle
import co.fallsoft.vipi.immersion.PhotoTextViewportOverlay
import co.fallsoft.vipi.immersion.canonicalLanguageTag
import co.fallsoft.vipi.immersion.rememberPhotoTextOverlayController
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.FullScreenPhotoViewer
import co.fallsoft.vipi.media.MediaContainerBounds
import co.fallsoft.vipi.media.ShareEtiquetteMode
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareRouteDestination
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Observes trusted friends and Groups v2 state and exports sanitized Direct Share targets and
 * Android dynamic shortcuts off the Main thread (clearing both on sign-out, guest-only, or account
 * deletion).
 */
@Composable
internal fun ShareRosterSyncEffect(model: VipiModel) {
    val context = LocalContext.current.applicationContext
    val session = model.chat
    val groups = session?.groups
    val userId = model.authentication.userID
    val isGuest = model.authentication.isGuest || session?.isGuest == true
    val deletionActive = model.deletion.active
    LaunchedEffect(
        userId,
        isGuest,
        deletionActive,
        session,
        session?.ready,
        session?.revision,
        session?.contacts?.size,
        session?.acceptedPeers?.size,
        session?.blockedPeers?.size,
        session?.pendingRequestPeers?.size,
        session?.peersNeedingRecovery?.size,
        groups,
        groups?.revision,
        groups?.groups?.size,
    ) {
        try {
            withContext(Dispatchers.IO) {
                ShareDirectShortcuts.syncTrustedTargets(
                    context = context,
                    session = session,
                    isSignedIn = userId != null,
                    isGuest = isGuest,
                    deletionActive = deletionActive,
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w("ShareRosterSync", "sync_failed:${error.javaClass.simpleName}")
        }
    }
}

/** Drives pending staged-share dispatch and renders every live [ShareHostOverlay]. */
@Composable
internal fun ShareHostOverlayHost(model: VipiModel) {
    val host = model.shareHost
    val session = model.chat
    LaunchedEffect(
        host.pendingShare,
        model.authentication.userID,
        model.authentication.isGuest,
        model.deletion.active,
        session,
        session?.ready,
        session?.groups?.revision,
    ) {
        if (host.pendingShare != null) {
            host.processPendingIfReady(model)
        }
    }
    when (val overlay = host.activeOverlay) {
        null -> Unit
        is ShareHostOverlay.ImmersionBrowser ->
            ImmersionBrowserSheet(
                initialUrl = overlay.url,
                sourceLanguage = model.knownLanguage,
                targetLanguage = model.targetLanguage,
                initialMode = BrowserImmersionMode.SHALLOW,
                translation = null,
                speech = null,
                onClose = { host.dismissOverlay() },
            )
        is ShareHostOverlay.TranslateGrammar ->
            ShareTranslateGrammarOverlay(
                overlay = overlay,
                knownLanguage = model.knownLanguage,
                targetLanguage = model.targetLanguage,
                allowCellularDownloads = model.allowCellularDownloads,
                onDismiss = { host.dismissOverlay() },
            )
        is ShareHostOverlay.OcrPhoto ->
            ShareOcrPhotoOverlay(
                overlay = overlay,
                knownLanguage = model.knownLanguage,
                targetLanguage = model.targetLanguage,
                onDismiss = { host.dismissOverlay() },
            )
        is ShareHostOverlay.ConversationDraft -> {
            val activeChat = session
            if (activeChat != null) {
                ShareConversationDraftSheet(
                    overlay = overlay,
                    chat = activeChat,
                    host = host,
                )
            } else {
                host.dismissOverlay()
            }
        }
        is ShareHostOverlay.MeCapture ->
            ShareMeCaptureSheet(
                overlay = overlay,
                host = host,
            )
        is ShareHostOverlay.Wayfind ->
            ShareWayfindSheet(
                overlay = overlay,
                onOpenInBrowser = { url ->
                    if (ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url)) {
                        host.activeOverlay = ShareHostOverlay.ImmersionBrowser(overlay.shareId, url)
                    }
                },
                onDismiss = { host.dismissOverlay() },
            )
        is ShareHostOverlay.StagedItemPreview ->
            ShareStagedItemPreviewSheet(
                overlay = overlay,
                onDismiss = { host.dismissOverlay() },
            )
    }
}

@Composable
private fun ShareTranslateGrammarOverlay(
    overlay: ShareHostOverlay.TranslateGrammar,
    knownLanguage: String,
    targetLanguage: String,
    allowCellularDownloads: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val translator = remember(context) { HybridLocalTranslation(context.applicationContext) }
    val languageId = remember { NativeMessageTranslationLanguage() }
    DisposableEffect(translator, languageId) {
        onDispose {
            translator.close()
            languageId.close()
        }
    }
    var translatedText by remember(overlay.shareId) { mutableStateOf<String?>(null) }
    var detectedLang by remember(overlay.shareId) { mutableStateOf<String?>(null) }
    var translating by remember(overlay.shareId) { mutableStateOf(true) }
    var grammarOpen by remember(overlay.shareId) { mutableStateOf(false) }

    LaunchedEffect(overlay.shareId, overlay.text, knownLanguage, targetLanguage) {
        translating = true
        val result =
            withContext(Dispatchers.IO) {
                val detected =
                    try {
                        languageId.identify(overlay.text)?.let(::canonicalLanguageTag)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        null
                    }
                val fromLang =
                    if (detected == canonicalLanguageTag(targetLanguage)) targetLanguage
                    else knownLanguage
                val toLang = if (fromLang == targetLanguage) knownLanguage else targetLanguage
                val translated =
                    try {
                        translator.translate(overlay.text, fromLang, toLang)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        null
                    }
                detected to translated
            }
        detectedLang = result.first
        translatedText = result.second
        translating = false
    }

    if (grammarOpen) {
        val (grammarText, grammarLang) =
            resolveShareGrammarTarget(
                sourceText = overlay.text,
                translatedText = translatedText,
                detectedLang = detectedLang,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
            )
        GrammarOverlayHost(
            target =
                GrammarSheetTarget(
                    messageId = "share-${overlay.shareId}",
                    text = grammarText,
                    language = grammarLang,
                ),
            onDismiss = { grammarOpen = false },
            allowCellularDownloads = allowCellularDownloads,
        )
        return
    }

    ShareBottomSheetFrame(
        title = stringResource(R.string.share_action_translate),
        testTag = "share-translate-grammar-sheet",
        onDismiss = onDismiss,
    ) {
        Text(
            text = overlay.text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("share-translate-source-text"),
        )
        HorizontalDivider()
        if (translating) {
            CircularProgressIndicator(modifier = Modifier.padding(vertical = 8.dp))
        } else {
            Text(
                text = translatedText ?: overlay.text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("share-translate-result-text"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { grammarOpen = true },
                modifier = Modifier.weight(1f).testTag("share-open-grammar-button"),
            ) {
                Text(stringResource(R.string.grammar_title))
            }
            OutlinedButton(
                onClick = { copyTextToClipboard(context, translatedText ?: overlay.text) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.empty_inbox_copy))
            }
        }
    }
}

@Composable
private fun ShareOcrPhotoOverlay(
    overlay: ShareHostOverlay.OcrPhoto,
    knownLanguage: String,
    targetLanguage: String,
    onDismiss: () -> Unit,
) {
    val textController =
        rememberPhotoTextOverlayController(
            attachmentId = "share-${overlay.shareId}",
            targetLanguage = targetLanguage,
            knownLanguage = knownLanguage,
            translation = null,
            audio = null,
        )
    LaunchedEffect(overlay.shareId) {
        if (!textController.active) {
            textController.toggle()
        }
    }
    FullScreenPhotoViewer(
        placeholder = null,
        senderName = overlay.filename,
        timestampLabel = stringResource(R.string.share_action_ocr),
        caption = overlay.caption,
        open = { withContext(Dispatchers.IO) { decodeStagedPhotoBitmap(overlay.imageFile) } },
        headerSecondaryAction = { PhotoTextHeaderToggle(textController) },
        viewportOverlay = { loadedBitmap, viewportState ->
            PhotoTextViewportOverlay(
                controller = textController,
                bitmap = loadedBitmap,
                viewport = viewportState,
            )
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun ShareConversationDraftSheet(
    overlay: ShareHostOverlay.ConversationDraft,
    chat: ChatSession,
    host: ShareHostCoordinator,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var caption by remember(overlay.shareId) { mutableStateOf(overlay.initialText) }
    var etiquette by remember(overlay.shareId) { mutableStateOf(overlay.etiquette) }
    var sending by remember(overlay.shareId) { mutableStateOf(false) }
    var errorText by remember(overlay.shareId) { mutableStateOf<String?>(null) }

    ShareBottomSheetFrame(
        title = stringResource(R.string.media_recipient, overlay.recipient.displayName),
        testTag = "share-conversation-draft-sheet",
        onDismiss = { if (!sending) host.dismissOverlay() },
    ) {
        overlay.items.forEach { item ->
            val sizeLabel =
                if (item.descriptor.sizeBytes > 0L) {
                    Formatter.formatShortFileSize(context, item.descriptor.sizeBytes)
                } else ""
            Text(
                text =
                    if (sizeLabel.isNotEmpty()) "${item.descriptor.filename} · $sizeLabel"
                    else item.descriptor.filename,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ShareEtiquetteMode.entries) { mode ->
                FilterChip(
                    selected = mode == etiquette,
                    enabled = !sending,
                    onClick = { etiquette = mode },
                    label = { Text(stringResource(etiquetteLabelRes(mode))) },
                )
            }
        }
        OutlinedTextField(
            value = caption,
            onValueChange = { caption = it },
            enabled = !sending,
            modifier = Modifier.fillMaxWidth().testTag("share-draft-caption"),
            placeholder = { Text(stringResource(R.string.media_caption_hint)) },
            maxLines = 4,
        )
        errorText?.let { msg ->
            Text(text = msg, color = MaterialTheme.colorScheme.error)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (overlay.stagedFiles.isEmpty()) {
                OutlinedButton(
                    enabled = !sending && caption.isNotBlank(),
                    onClick = { host.copyDraftToComposer(chat, overlay, caption) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.group_copy_to_draft))
                }
            }
            Button(
                enabled = !sending && (overlay.stagedFiles.isNotEmpty() || caption.isNotBlank()),
                onClick = {
                    sending = true
                    errorText = null
                    scope.launch {
                        val res = host.commitConversationDraft(chat, overlay, caption, etiquette)
                        sending = false
                        res.onFailure { failure ->
                            errorText =
                                ChatSession.explanation(
                                    context,
                                    failure as? Exception ?: Exception(),
                                )
                        }
                    }
                },
                modifier = Modifier.weight(1f).testTag("share-draft-send-button"),
            ) {
                Text(stringResource(if (sending) R.string.photo_sending else R.string.media_send))
            }
        }
    }
}

@Composable
private fun ShareMeCaptureSheet(
    overlay: ShareHostOverlay.MeCapture,
    host: ShareHostCoordinator,
) {
    val context = LocalContext.current
    val accepted = overlay.record.items.filter { it.rejectedReason == null }
    val firstText =
        accepted.firstOrNull { !it.descriptor.textOrUrl.isNullOrBlank() }?.descriptor?.textOrUrl
    val firstImageItem = accepted.firstOrNull {
        it.descriptor.kind == SharePayloadKind.IMAGE && it.relativePath != null
    }
    val firstImageFile = firstImageItem?.relativePath?.let { overlay.stagedFiles[it] }

    ShareBottomSheetFrame(
        title = stringResource(R.string.share_target_me),
        testTag = "share-me-capture-sheet",
        onDismiss = { host.dismissOverlay() },
    ) {
        if (!firstText.isNullOrBlank()) {
            Text(
                text = firstText,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("share-me-text-preview"),
            )
        }
        accepted.forEach { item ->
            val sizeLabel =
                if (item.descriptor.sizeBytes > 0L) {
                    Formatter.formatShortFileSize(context, item.descriptor.sizeBytes)
                } else ""
            Text(
                text =
                    listOfNotNull(
                            item.descriptor.filename,
                            item.descriptor.mimeType,
                            sizeLabel.takeIf { it.isNotEmpty() },
                        )
                        .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!firstText.isNullOrBlank()) {
                Button(
                    onClick = { host.transitionMeToTranslate(overlay, firstText) },
                    modifier = Modifier.weight(1f).testTag("share-me-translate-btn"),
                ) {
                    Text(stringResource(R.string.share_action_translate))
                }
                if (ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(firstText)) {
                    OutlinedButton(
                        onClick = { host.transitionMeToBrowser(overlay, firstText) },
                        modifier = Modifier.weight(1f).testTag("share-me-browser-btn"),
                    ) {
                        Text(stringResource(R.string.share_action_browser))
                    }
                }
            } else if (firstImageFile != null) {
                Button(
                    onClick = {
                        host.transitionMeToOcr(
                            overlay,
                            firstImageFile,
                            firstImageItem.descriptor.filename,
                        )
                    },
                    modifier = Modifier.weight(1f).testTag("share-me-ocr-btn"),
                ) {
                    Text(stringResource(R.string.share_action_ocr))
                }
            } else {
                Button(
                    onClick = { host.dismissOverlay() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.photo_close))
                }
            }
        }
    }
}

@Composable
private fun ShareWayfindSheet(
    overlay: ShareHostOverlay.Wayfind,
    onOpenInBrowser: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val isHttps = ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(overlay.locationUri)
    ShareBottomSheetFrame(
        title = stringResource(R.string.share_action_wayfind),
        testTag = "share-wayfind-sheet",
        onDismiss = onDismiss,
    ) {
        Text(
            text = overlay.locationUri,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("share-wayfind-uri"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val safeUri = ShareHostCoordinator.safeWayfindUri(overlay.safeExternalUri)
                    val launched =
                        if (safeUri != null) {
                            runCatching {
                                val intent =
                                    Intent(Intent.ACTION_VIEW, Uri.parse(safeUri))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                                .isSuccess
                        } else {
                            false
                        }
                    if (!launched) {
                        copyTextToClipboard(context, overlay.locationUri)
                    }
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.browser_open_external))
            }
            if (isHttps) {
                OutlinedButton(
                    onClick = { onOpenInBrowser(overlay.locationUri) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.share_action_browser))
                }
            } else {
                OutlinedButton(
                    onClick = { copyTextToClipboard(context, overlay.locationUri) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.empty_inbox_copy))
                }
            }
        }
    }
}

@Composable
private fun ShareStagedItemPreviewSheet(
    overlay: ShareHostOverlay.StagedItemPreview,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sizeLabel = Formatter.formatShortFileSize(context, overlay.sizeBytes)
    val durationLabel = overlay.durationMs?.let { "${it / 1000.0}s" }
    val titleRes =
        if (overlay.destination == ShareRouteDestination.IMPORT_AVATAR_PACK) {
            R.string.share_action_import_avatar
        } else {
            R.string.share_action_custom_sound
        }
    ShareBottomSheetFrame(
        title = stringResource(titleRes),
        testTag = "share-staged-preview-sheet",
        onDismiss = onDismiss,
    ) {
        Text(text = overlay.filename, style = MaterialTheme.typography.titleSmall)
        Text(
            text = listOfNotNull(overlay.mimeType, sizeLabel, durationLabel).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.photo_close))
        }
    }
}

@Composable
private fun ShareBottomSheetFrame(
    title: String,
    testTag: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.44f))
                .clickable(onClick = onDismiss)
                .testTag(testTag),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier =
                Modifier.fillMaxWidth()
                    .clickable(enabled = false) {}
                    .navigationBarsPadding()
                    .imePadding(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.photo_close)) }
                }
                content()
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

private fun decodeStagedPhotoBitmap(file: File, maxDimension: Int = 2048): Bitmap {
    MediaContainerBounds.validateImageContainerBounds(
        file = file,
        maxBytes = AttachmentRepository.RAW_STAGING_MAX_BYTES,
    )
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        require(info.mimeType.startsWith("image/"))
        val size = info.size
        val scale = minOf(1.0, maxDimension.toDouble() / maxOf(size.width, size.height))
        if (scale < 1.0) {
            decoder.setTargetSize(
                maxOf(1, (size.width * scale).toInt()),
                maxOf(1, (size.height * scale).toInt()),
            )
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText("Vipi", text))
}

internal fun resolveShareGrammarTarget(
    sourceText: String,
    translatedText: String?,
    detectedLang: String?,
    knownLanguage: String,
    targetLanguage: String,
): Pair<String, String> {
    val normTarget = canonicalLanguageTag(targetLanguage)
    val normKnown = canonicalLanguageTag(knownLanguage)
    val normDetected = detectedLang?.let(::canonicalLanguageTag)
    if (normDetected == normTarget) {
        return sourceText to normTarget
    }
    if (
        normDetected != null &&
            normDetected != normKnown &&
            normDetected in GrammarCatalog.FLAGSHIP_LANGUAGES
    ) {
        return sourceText to normDetected
    }
    val cleanTranslated = translatedText?.takeIf { it.isNotBlank() }
    return if (cleanTranslated != null) {
        cleanTranslated to
            GrammarLanguageDetection.detectForMessage(cleanTranslated, normTarget, normKnown)
    } else {
        sourceText to
            GrammarLanguageDetection.detectForMessage(
                sourceText,
                normDetected ?: normTarget,
                normKnown,
            )
    }
}
