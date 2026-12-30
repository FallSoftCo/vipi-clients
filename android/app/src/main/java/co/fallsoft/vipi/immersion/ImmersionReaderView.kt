package co.fallsoft.vipi.immersion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Calm native Compose Reader View for Deep web immersion. Renders extracted article blocks in a
 * [LazyColumn] using Vipi's Guava/ink palette with zero layout shift (`0` CLS) during
 * Hold-to-Reveal and never hijacks taps on words or links.
 */
@Composable
internal fun ImmersionReaderView(
    article: ReaderArticle,
    translatedTitle: String?,
    paragraphs: List<TranslatedReaderParagraph>,
    listState: LazyListState,
    revealed: Boolean,
    accessibilityRevealed: Boolean,
    onTouchRevealedChange: (Boolean) -> Unit,
    onAccessibilityRevealedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    targetLanguage: String = "",
) {
    val palette = vipiPalette()
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val effectiveRevealed = revealed || accessibilityRevealed
    val revealAlpha by
        animateFloatAsState(
            targetValue = if (effectiveRevealed) 1f else 0f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "reader-reveal-alpha",
        )
    val revealActionLabel = stringResource(R.string.browser_reader_action_show_original)
    val translationActionLabel = stringResource(R.string.browser_reader_action_show_translation)
    val karaokeState = remember(article.url) { ReaderKaraokeState() }

    DisposableEffect(Unit) { onDispose { onTouchRevealedChange(false) } }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(palette.canvas)
                .testTag("immersion-reader-view")
                .semantics {
                    customActions =
                        listOf(
                            CustomAccessibilityAction(revealActionLabel) {
                                onAccessibilityRevealedChange(true)
                                true
                            },
                            CustomAccessibilityAction(translationActionLabel) {
                                onAccessibilityRevealedChange(false)
                                onTouchRevealedChange(false)
                                true
                            },
                        )
                }
                .pointerInput(view) {
                    detectTapGestures(
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                onTouchRevealedChange(false)
                            }
                        },
                        onLongPress = {
                            onTouchRevealedChange(true)
                            VipiHaptics.immersionRevealHold(view)
                        },
                    )
                },
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier.widthIn(max = 680.dp)
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "reader-header") {
                ReaderArticleHeader(
                    article = article,
                    translatedTitle = translatedTitle,
                    revealAlpha = revealAlpha,
                    effectiveRevealed = effectiveRevealed,
                    palette = palette,
                    karaokeActive = karaokeState.active,
                    canStartKaraoke = paragraphs.isNotEmpty(),
                    onToggleKaraoke = {
                        if (karaokeState.active) {
                            karaokeState.stop()
                        } else {
                            val first = paragraphs.firstOrNull() ?: return@ReaderArticleHeader
                            val text = first.translatedText ?: first.paragraph.text
                            karaokeState.start(text, index = 0)
                        }
                    },
                )
            }
            items(items = paragraphs, key = { it.paragraph.id }) { entry ->
                ReaderParagraphBlock(
                    entry = entry,
                    revealAlpha = revealAlpha,
                    effectiveRevealed = effectiveRevealed,
                    palette = palette,
                    targetLanguage = targetLanguage,
                )
            }
        }

        if (karaokeState.active) {
            ReaderKaraokeBanner(
                state = karaokeState,
                hasNextParagraph = karaokeState.paragraphIndex + 1 < paragraphs.size,
                palette = palette,
                onNextParagraph = {
                    val nextIdx = karaokeState.paragraphIndex + 1
                    val next = paragraphs.getOrNull(nextIdx) ?: return@ReaderKaraokeBanner
                    karaokeState.start(next.translatedText ?: next.paragraph.text, index = nextIdx)
                },
                onClose = { karaokeState.stop() },
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }

        AnimatedVisibility(
            visible = effectiveRevealed && !karaokeState.active,
            enter = fadeIn(VipiMotion.fadeSpec(motionEnabled)),
            exit = fadeOut(VipiMotion.fadeSpec(motionEnabled)),
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 18.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = palette.practiceFill,
                shadowElevation = 2.dp,
                modifier = Modifier.border(1.dp, palette.outline.copy(alpha = 0.28f), CircleShape),
            ) {
                Text(
                    text = stringResource(R.string.browser_reader_showing_original),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.practiceInk,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun ReaderArticleHeader(
    article: ReaderArticle,
    translatedTitle: String?,
    revealAlpha: Float,
    effectiveRevealed: Boolean,
    palette: VipiPalette,
    karaokeActive: Boolean,
    canStartKaraoke: Boolean,
    onToggleKaraoke: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val siteLabel =
            article.siteName.ifBlank { ImmersionBrowserUrlPolicy.displayHost(article.url) }
        if (siteLabel.isNotBlank()) {
            Text(
                text = siteLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.action,
            )
            Spacer(Modifier.height(6.dp))
        }
        if (article.title.isNotBlank()) {
            StableRevealText(
                original = article.title,
                translated = translatedTitle,
                isPending = false,
                revealAlpha = revealAlpha,
                effectiveRevealed = effectiveRevealed,
                style =
                    MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 32.sp,
                    ),
                color = palette.ink,
                pendingColor = palette.ink,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (article.byline.isNotBlank()) {
            Text(
                text = article.byline,
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondary,
            )
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.browser_reader_hold_hint),
                style = MaterialTheme.typography.labelSmall,
                color = palette.secondary,
                modifier = Modifier.weight(1f),
            )
            if (canStartKaraoke) {
                ReaderKaraokeHeaderToggle(
                    active = karaokeActive,
                    palette = palette,
                    onToggle = onToggleKaraoke,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = palette.separator)
    }
}

@Composable
private fun ReaderParagraphBlock(
    entry: TranslatedReaderParagraph,
    revealAlpha: Float,
    effectiveRevealed: Boolean,
    palette: VipiPalette,
    targetLanguage: String,
) {
    val isPending = entry.status == ReaderParagraphStatus.PENDING
    val pendingInk = palette.ink.copy(alpha = 0.72f)
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .registerViewportSpeech(
                    id = "reader:${entry.paragraph.id}",
                    text = entry.translatedText ?: entry.paragraph.text,
                    language = targetLanguage,
                    sourceKind = ViewportSpeechMatcherCore.SourceKind.READER_PARAGRAPH,
                )
    ) {
        when (entry.paragraph.kind) {
            ReaderParagraphKind.HEADING -> {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    StableRevealText(
                        original = entry.paragraph.text,
                        translated = entry.translatedText,
                        isPending = isPending,
                        revealAlpha = revealAlpha,
                        effectiveRevealed = effectiveRevealed,
                        style =
                            MaterialTheme.typography.titleMedium.copy(
                                fontSize = 19.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        color = palette.ink,
                        pendingColor = pendingInk,
                    )
                }
            }
            ReaderParagraphKind.QUOTE -> {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surface)
                            .border(1.dp, palette.separator, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier.padding(top = 3.dp)
                            .width(3.dp)
                            .height(22.dp)
                            .background(palette.action, RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        StableRevealText(
                            original = entry.paragraph.text,
                            translated = entry.translatedText,
                            isPending = isPending,
                            revealAlpha = revealAlpha,
                            effectiveRevealed = effectiveRevealed,
                            style =
                                MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 17.sp,
                                    lineHeight = 27.sp,
                                    fontStyle = FontStyle.Italic,
                                ),
                            color = palette.ink,
                            pendingColor = pendingInk,
                        )
                    }
                }
            }
            ReaderParagraphKind.LIST_ITEM -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier.padding(top = 11.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(palette.action)
                    )
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        StableRevealText(
                            original = entry.paragraph.text,
                            translated = entry.translatedText,
                            isPending = isPending,
                            revealAlpha = revealAlpha,
                            effectiveRevealed = effectiveRevealed,
                            style =
                                MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 17.sp,
                                    lineHeight = 28.sp,
                                ),
                            color = palette.ink,
                            pendingColor = pendingInk,
                        )
                    }
                }
            }
            ReaderParagraphKind.PARAGRAPH -> {
                StableRevealText(
                    original = entry.paragraph.text,
                    translated = entry.translatedText,
                    isPending = isPending,
                    revealAlpha = revealAlpha,
                    effectiveRevealed = effectiveRevealed,
                    style =
                        MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 18.sp,
                            lineHeight = 29.sp,
                        ),
                    color = palette.ink,
                    pendingColor = pendingInk,
                )
            }
        }
    }
}

/**
 * Dual-layer crossfade reserving `max(translated, original)` height so Hold-to-Reveal incurs
 * strictly zero layout shift (`0` CLS).
 */
@Composable
private fun StableRevealText(
    original: String,
    translated: String?,
    isPending: Boolean,
    revealAlpha: Float,
    effectiveRevealed: Boolean,
    style: TextStyle,
    color: Color,
    pendingColor: Color,
) {
    val hasDistinctTranslation = !translated.isNullOrBlank() && translated != original
    if (!hasDistinctTranslation) {
        Text(
            text = original,
            style = ArabicTypography.scaledTextStyle(style, original),
            color = if (isPending) pendingColor else color,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    Box(Modifier.fillMaxWidth()) {
        Text(
            text = translated,
            style = ArabicTypography.scaledTextStyle(style, translated),
            color = color,
            modifier =
                Modifier.fillMaxWidth()
                    .graphicsLayer { alpha = 1f - revealAlpha }
                    .then(if (effectiveRevealed) Modifier.clearAndSetSemantics {} else Modifier),
        )
        Text(
            text = original,
            style = ArabicTypography.scaledTextStyle(style, original),
            color = color,
            modifier =
                Modifier.fillMaxWidth()
                    .graphicsLayer { alpha = revealAlpha }
                    .then(if (!effectiveRevealed) Modifier.clearAndSetSemantics {} else Modifier),
        )
    }
}
