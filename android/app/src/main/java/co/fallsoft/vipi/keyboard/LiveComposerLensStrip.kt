package co.fallsoft.vipi.keyboard

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ArabicTypography
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

internal val UNIFIED_LENS_STRIP_HEIGHT = 38.dp

/**
 * Single unified `LiveComposerLens` strip seated directly above the 4 key rows.
 *
 * Enforces the strict single-strip invariant:
 * - While actively typing (`UnifiedStripMode.CANDIDATES`), displays the language toggle pill,
 *   optional phonetic-hint toggle, and quiet inline word/transliteration suggestions.
 * - After an idle pause (`UnifiedStripMode.LIVE_LENS_PREVIEW`), cross-fades in place inside the
 *   exact same `38.dp` band to show the target-language preview — zero stacked dual toolbars, zero
 *   nested cards, and zero AI-isms.
 */
@Composable
internal fun LiveComposerLensStrip(
    stripState: UnifiedComposerStripState,
    onToggleLanguage: () -> Unit,
    onTogglePhoneticHints: () -> Unit,
    onSelectCandidate: (String) -> Unit,
    onTapLensPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (stripState.stripCount == 0 || stripState.mode == UnifiedStripMode.HIDDEN_BY_OS_FALLBACK) {
        return
    }
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val pillShape = RoundedCornerShape(12.dp)
    val langSwitchDesc =
        stringResource(R.string.keyboard_a11y_language_toggle, stripState.languagePillLabel)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(UNIFIED_LENS_STRIP_HEIGHT)
                .background(palette.surface)
                .testTag("vipi-keyboard-unified-lens-strip")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier =
                    Modifier.clip(pillShape)
                        .background(
                            if (stripState.isPracticeActive) {
                                palette.practiceFill.copy(alpha = 0.36f)
                            } else {
                                palette.subdued
                            }
                        )
                        .border(
                            width = 1.dp,
                            color =
                                if (stripState.isPracticeActive) {
                                    palette.practiceInk.copy(alpha = 0.22f)
                                } else {
                                    palette.separator
                                },
                            shape = pillShape,
                        )
                        .clickable(role = Role.Button, onClick = onToggleLanguage)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .semantics { contentDescription = langSwitchDesc }
                        .testTag("vipi-keyboard-lang-pill"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stripState.languagePillLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (stripState.isPracticeActive) palette.practiceInk else palette.ink,
                    maxLines = 1,
                )
            }

            if (stripState.showPhoneticHintToggle) {
                PhoneticHintsPill(
                    enabled = stripState.phoneticHintsEnabled,
                    onToggle = onTogglePhoneticHints,
                )
            }

            Crossfade(
                targetState = stripState.mode,
                animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
                modifier = Modifier.weight(1f).fillMaxHeight(),
                label = "unified-lens-strip-mode",
            ) { activeMode ->
                if (
                    activeMode == UnifiedStripMode.LIVE_LENS_PREVIEW &&
                        stripState.lensPreview != null
                ) {
                    InlineLensPreviewBand(
                        stripState = stripState,
                        onTapLensPreview = onTapLensPreview,
                    )
                } else {
                    InlineCandidatesBand(
                        candidates = stripState.candidates,
                        isRtl = stripState.isRtl,
                        languageCode = stripState.activeLanguageCode,
                        onSelectCandidate = onSelectCandidate,
                    )
                }
            }
        }

        Box(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.separator)
        )
    }
}

@Composable
private fun PhoneticHintsPill(
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val palette = vipiPalette()
    val shape = RoundedCornerShape(10.dp)
    val a11yDesc =
        if (enabled) stringResource(R.string.keyboard_a11y_phonetic_hints_on)
        else stringResource(R.string.keyboard_a11y_phonetic_hints_off)
    val shortTitle = stringResource(R.string.keyboard_phonetic_hints_pill)

    Box(
        modifier =
            Modifier.clip(shape)
                .background(if (enabled) palette.subdued else palette.canvas)
                .border(1.dp, palette.separator, shape)
                .clickable(role = Role.Switch, onClick = onToggle)
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .semantics { contentDescription = "$shortTitle: $a11yDesc" }
                .testTag("vipi-keyboard-phonetic-toggle"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "ab",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
            color = if (enabled) palette.ink else palette.secondary.copy(alpha = 0.65f),
            maxLines = 1,
        )
    }
}

@Composable
private fun InlineCandidatesBand(
    candidates: List<String>,
    isRtl: Boolean,
    languageCode: String,
    onSelectCandidate: (String) -> Unit,
) {
    val palette = vipiPalette()
    val textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr
    Row(
        modifier = Modifier.fillMaxWidth().fillMaxHeight().testTag("vipi-keyboard-candidates-row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        candidates.take(3).forEachIndexed { idx, candidate ->
            if (idx > 0) {
                Box(modifier = Modifier.width(1.dp).height(18.dp).background(palette.separator))
            }
            val baseStyle =
                MaterialTheme.typography.bodyMedium.copy(
                    textDirection = textDirection,
                    fontWeight = if (idx == 0) FontWeight.Medium else FontWeight.Normal,
                )
            Box(
                modifier =
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Button) { onSelectCandidate(candidate) }
                        .padding(horizontal = 6.dp)
                        .testTag("vipi-keyboard-candidate-$idx"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = candidate,
                    style = ArabicTypography.scaledTextStyle(baseStyle, candidate, languageCode),
                    color = if (idx == 0) palette.ink else palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun InlineLensPreviewBand(
    stripState: UnifiedComposerStripState,
    onTapLensPreview: () -> Unit,
) {
    val preview = stripState.lensPreview ?: return
    val palette = vipiPalette()
    val showOrigDesc = stringResource(R.string.keyboard_lens_show_original)
    val previewRtl =
        ArabicTypography.isArabicScriptLanguage(preview.spokenLanguage) ||
            preview.spokenLanguage == "he" ||
            stripState.isRtl
    val textStyle =
        ArabicTypography.scaledTextStyle(
                MaterialTheme.typography.bodyMedium,
                preview.displayText,
                preview.spokenLanguage,
            )
            .copy(
                fontWeight = FontWeight.Medium,
                textDirection = if (previewRtl) TextDirection.Rtl else TextDirection.Ltr,
            )

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .fillMaxHeight()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.practiceFill.copy(alpha = 0.18f))
                .clickable(role = Role.Button, onClick = onTapLensPreview)
                .padding(horizontal = 10.dp)
                .semantics { contentDescription = "${preview.displayText}. $showOrigDesc" }
                .testTag("vipi-keyboard-inline-lens-preview"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = preview.displayText,
            style = textStyle,
            color = palette.practiceInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
            textAlign = if (previewRtl) TextAlign.End else TextAlign.Start,
        )
    }
}
