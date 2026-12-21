package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.LocalImmersionBrowserOpener
import co.fallsoft.vipi.immersion.translateLinkTitleIfReady
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException

internal object LinkThumbnailCache {
    private val cache =
        object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }

    fun get(encoded: String): Bitmap? = cache.get(encoded)?.takeIf { !it.isRecycled }

    fun put(encoded: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) cache.put(encoded, bitmap)
    }

    fun clear() {
        cache.evictAll()
    }
}

internal fun formatQuotedReplySnippet(
    translated: co.fallsoft.vipi.immersion.FullMessageTranslation?,
    originalText: String?,
    fallbackExcerpt: String,
): String {
    if (translated == null) return originalText ?: fallbackExcerpt
    val words = translated.words.orEmpty()
    if (words.isEmpty()) return translated.practiceReading ?: translated.practiceText
    val showReading = !translated.practiceReading.isNullOrBlank()
    val raw = if (showReading) translated.practiceReading!! else translated.practiceText
    return co.fallsoft.vipi.immersion.ImmersionBidiText.isolateInsertedRanges(
            text = raw,
            highlights =
                co.fallsoft.vipi.immersion.WordReplacement.ranges(words, reading = showReading),
            spoken = null,
            dominantLanguage = translated.inputLanguage,
            practiceLanguage = translated.practiceLanguage,
        )
        .text
}

@Composable
internal fun QuoteStrip(
    author: String,
    snippet: String,
    jump: (() -> Unit)? = null,
    remove: (() -> Unit)? = null,
    onBounds: ((Rect) -> Unit)? = null,
    dominantLanguage: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(
                start = 6.dp,
                end = 6.dp,
                top = if (onBounds != null) 8.dp else 6.dp,
                bottom = 2.dp,
            )
            .then(
                if (onBounds == null) Modifier
                else Modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) }
            )
            .background(colors.onSurface.copy(alpha = .08f), RoundedCornerShape(9.dp))
            .then(
                when {
                    jump == null -> Modifier
                    onBounds != null ->
                        Modifier.semantics(mergeDescendants = true) {
                            role = Role.Button
                            onClick {
                                jump()
                                true
                            }
                        }
                    else -> Modifier.clickable(onClick = jump)
                }
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(3.dp)
                .height(32.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                author,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val snippetDirection =
                when (
                    co.fallsoft.vipi.immersion.ImmersionBidiText.resolveBaseTextDirection(
                        dominantLanguage = dominantLanguage,
                        text = snippet,
                        preferDominantLanguage = !dominantLanguage.isNullOrBlank(),
                    )
                ) {
                    android.view.View.TEXT_DIRECTION_RTL ->
                        androidx.compose.ui.text.style.TextDirection.Rtl
                    android.view.View.TEXT_DIRECTION_LTR ->
                        androidx.compose.ui.text.style.TextDirection.Ltr
                    else -> androidx.compose.ui.text.style.TextDirection.Content
                }
            Text(
                snippet,
                style =
                    co.fallsoft.vipi.immersion.ArabicTypography.scaledTextStyle(
                        MaterialTheme.typography.bodySmall.copy(textDirection = snippetDirection),
                        snippet,
                        dominantLanguage,
                    ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (remove != null)
            IconButton(remove) {
                Icon(Icons.Outlined.Close, stringResource(R.string.message_remove_quote))
            }
    }
}

@Composable
internal fun SnapshotCard(
    value: LinkSnapshot,
    showThumbnail: Boolean = true,
    translation: ConversationTranslation? = null,
    showingMeaning: Boolean = false,
    remove: (() -> Unit)? = null,
) {
    val launcher = LocalUriHandler.current
    val openInImmersionBrowser = LocalImmersionBrowserOpener.current
    val motionEnabled = rememberVipiMotionEnabled()
    var immersedTitle by remember(value.title, translation) { mutableStateOf<String?>(null) }
    LaunchedEffect(value.title, translation, translation?.modelRevision) {
        immersedTitle = translation?.translateLinkTitleIfReady(value.title)
    }
    val displayTitle = if (showingMeaning) value.title else (immersedTitle ?: value.title)
    Row(
        Modifier.padding(8.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .then(
                if (remove == null && showThumbnail)
                    Modifier.clickable {
                        if (openInImmersionBrowser != null) openInImmersionBrowser(value.url)
                        else runCatching { launcher.openUri(value.url) }
                    }
                else Modifier
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val thumbnailRaw = if (showThumbnail) value.thumbnail else null
        val cachedImage = remember(thumbnailRaw) { thumbnailRaw?.let(LinkThumbnailCache::get) }
        var image by remember(thumbnailRaw) { mutableStateOf(cachedImage) }
        LaunchedEffect(thumbnailRaw) {
            if (thumbnailRaw == null) {
                image = null
            } else if (image == null) {
                val decoded =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        suspendRunCatching {
                            val bytes = Base64.getDecoder().decode(thumbnailRaw)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                            .getOrNull()
                    }
                if (decoded != null) LinkThumbnailCache.put(thumbnailRaw, decoded)
                image = decoded
            }
        }
        image?.let { bmp -> Image(bmp.asImageBitmap(), null, Modifier.size(42.dp)) }
        Column(Modifier.weight(1f, fill = false)) {
            AnimatedContent(
                targetState = displayTitle,
                transitionSpec = {
                    fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)) togetherWith
                        fadeOut(VipiMotion.inkCrossfadeSpec(motionEnabled))
                },
                label = "link-snapshot-title",
            ) { shownTitle ->
                Text(
                    shownTitle,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                value.host,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (remove != null)
            IconButton(remove) {
                Icon(Icons.Outlined.Close, stringResource(R.string.message_remove_preview))
            }
    }
}

internal const val LINK_PREVIEW_DEBOUNCE_MS = 450L

internal suspend fun resolveDebouncedLinkPreview(
    url: String,
    debounceMs: Long,
    token: Int,
    currentToken: () -> Int,
    fetch: suspend (String) -> LinkSnapshot?,
): Pair<Boolean, LinkSnapshot?> {
    if (debounceMs > 0L) kotlinx.coroutines.delay(debounceMs)
    if (token != currentToken()) return false to null
    val result =
        try {
            fetch(url)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    return (token == currentToken()) to result
}

@Composable
internal fun ActionComposer(
    draft: MessageActionDraft,
    text: String,
    auto: Boolean,
    author: (UUID) -> String,
    quoteText: String? = null,
    debounceMs: Long = LINK_PREVIEW_DEBOUNCE_MS,
    fetch: suspend (String) -> LinkSnapshot? = SenderLinkPreview::load,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val reply = draft.features.reply
    var lastReply by remember { mutableStateOf(reply) }
    if (reply != null) lastReply = reply
    AnimatedVisibility(
        visible = reply != null,
        enter =
            expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        lastReply?.let {
            QuoteStrip(author(it.sender), quoteText ?: it.excerpt, remove = { draft.quote(null) })
        }
    }
    val url = remember(text) { ChatFeatures.links(text).firstOrNull() }
    var requested by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    val generationRef = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    val actual = draft.features.preview
    LaunchedEffect(url, requested, auto) {
        val token = generationRef.incrementAndGet()
        if (actual != null && actual.url != url) draft.preview(null)
        if (url == null || actual?.url == url || (!requested && (!auto || draft.suppressed == url)))
            return@LaunchedEffect
        val (fresh, result) =
            resolveDebouncedLinkPreview(
                url = url,
                debounceMs = if (requested) 0L else debounceMs,
                token = token,
                currentToken = { generationRef.get() },
                fetch = fetch,
            )
        if (!fresh) return@LaunchedEffect
        if (result != null) draft.preview(result) else failed = true
    }
    var lastUrl by remember { mutableStateOf(url) }
    var lastActual by remember { mutableStateOf(actual) }
    if (url != null) {
        lastUrl = url
        lastActual = actual
    }
    AnimatedVisibility(
        visible = url != null,
        enter =
            expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        val activeUrl = url ?: lastUrl
        val activePreview = actual ?: lastActual
        if (activeUrl != null) {
            if (activePreview?.url == activeUrl)
                SnapshotCard(activePreview) {
                    draft.preview(null, activeUrl)
                    requested = false
                }
            else if (failed)
                Text(
                    stringResource(R.string.message_preview_unavailable),
                    Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            else
                TextButton({ requested = true }, enabled = !requested) {
                    Text(
                        stringResource(
                            if (requested) R.string.message_preview_loading
                            else R.string.message_add_preview
                        )
                    )
                }
        }
    }
}
