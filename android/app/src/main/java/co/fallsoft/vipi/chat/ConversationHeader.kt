package co.fallsoft.vipi.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageChoiceItem
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.rememberPracticeOptions
import java.util.UUID

private val iconSize = 20.dp
private val labelGap = 5.dp
private val chipPadding = 8.dp
private val headerGap = 4.dp
private val avatarSize = 34.dp
private val nameGap = 8.dp

internal data class ConversationHeaderLayout(
    val trailingTargets: Int,
    val centerWidthDp: Float,
    val minimumNameDp: Float,
    val controlLabels: Boolean,
    val secondRow: Boolean,
    val showAvatar: Boolean,
    val availableIdentityWidthDp: Float,
)

internal fun computeConversationHeaderLayout(
    maxWidthDp: Float,
    nameWidthDp: Float,
    nameFontSizeDp: Float,
    streak: Int,
    streakWidthDp: Float,
    fullActionWidthDp: Float,
    iconActionWidthDp: Float,
    hasCallButton: Boolean,
    overflowActionCount: Int,
): ConversationHeaderLayout {
    val safeOverflow = overflowActionCount.coerceAtLeast(1)
    val trailingTargets = 1 + safeOverflow + if (hasCallButton) 1 else 0
    val centerWidthDp = maxWidthDp - 48f * trailingTargets
    val readableFloor =
        if (trailingTargets > 2 || streak >= 2) {
            maxOf(108f, nameFontSizeDp * 5f)
        } else {
            nameFontSizeDp * 2f
        }
    val minimumNameDp = minOf(nameWidthDp, readableFloor)
    val minimumIdentityDp = minimumNameDp + streakWidthDp + headerGap.value
    val avatarSpaceDp = avatarSize.value + nameGap.value
    val controlLabels = centerWidthDp >= minimumIdentityDp + avatarSpaceDp + fullActionWidthDp
    val secondRow = centerWidthDp < minimumIdentityDp + iconActionWidthDp
    val showAvatar =
        secondRow || centerWidthDp >= minimumIdentityDp + avatarSpaceDp + iconActionWidthDp
    val activeActionWidthDp =
        if (secondRow) 0f
        else (if (controlLabels) fullActionWidthDp else iconActionWidthDp) + headerGap.value
    val activeAvatarWidthDp = if (showAvatar) avatarSpaceDp else 0f
    val availableIdentityWidthDp =
        (centerWidthDp -
                activeAvatarWidthDp -
                streakWidthDp -
                activeActionWidthDp -
                headerGap.value)
            .coerceAtLeast(0f)
    return ConversationHeaderLayout(
        trailingTargets = trailingTargets,
        centerWidthDp = centerWidthDp,
        minimumNameDp = minimumNameDp,
        controlLabels = controlLabels,
        secondRow = secondRow,
        showAvatar = showAvatar,
        availableIdentityWidthDp = availableIdentityWidthDp,
    )
}

@Composable
internal fun ConversationHeader(
    name: String,
    peer: UUID,
    autoplay: Boolean,
    audioAvailable: Boolean,
    onAutoplay: () -> Unit,
    mode: ImmersionMode,
    onMode: (() -> Unit)?,
    minHeight: Dp,
    modifier: Modifier,
    subtitle: String? = null,
    compactSubtitle: String? = null,
    onIdentityClick: (() -> Unit)? = null,
    identityClickLabel: String? = null,
    streak: Int = 0,
    groupStreak: Boolean = false,
    languageSource: String? = null,
    languageTarget: String? = null,
    languageDefaultTarget: String? = null,
    languageUsesDefault: Boolean = true,
    onLanguage: ((String) -> Unit)? = null,
    onUseDefaultLanguage: (() -> Unit)? = null,
    callButton: (@Composable () -> Unit)? = null,
    overflowActionCount: Int = 1,
    back: @Composable () -> Unit,
    overflow: @Composable () -> Unit,
) {
    val autoplayLabel = stringResource(R.string.autoplay_label)
    val shallow = stringResource(R.string.immersion_mode_words_short)
    val deep = stringResource(R.string.immersion_mode_full)
    val languageLabel = stringResource(R.string.conversation_language)
    val languageChange = stringResource(R.string.conversation_language_change)
    val useDefault =
        stringResource(
            R.string.conversation_language_use_default,
            languageDefaultTarget?.let(::languageName).orEmpty(),
        )
    val labelStyle = MaterialTheme.typography.labelLarge
    val nameStyle = MaterialTheme.typography.titleLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun width(text: String, style: TextStyle) =
        with(density) {
            measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp()
        }
    val autoplayWidth = width(autoplayLabel, labelStyle)
    val modeWidth = maxOf(width(shallow, labelStyle), width(deep, labelStyle))
    fun chipWidth(label: Dp) = maxOf(48.dp, chipPadding * 2 + iconSize + labelGap + label)
    val nameWidth = width(name, nameStyle)
    val showLanguage = languageTarget != null && onLanguage != null
    val languageFullLabel = languageTarget?.let(::languageName).orEmpty()
    val languageCodeLabel = languageTarget?.uppercase().orEmpty()
    val languageFullWidth =
        if (showLanguage) chipWidth(width(languageFullLabel, labelStyle)) else 0.dp
    val languageCodeWidth =
        if (showLanguage) maxOf(56.dp, chipWidth(width(languageCodeLabel, labelStyle))) else 0.dp
    val controlCount = 1 + (if (onMode == null) 0 else 1) + (if (showLanguage) 1 else 0)
    val actionGap = headerGap * (controlCount - 1)
    val fullActionWidth =
        languageFullWidth +
            chipWidth(autoplayWidth) +
            (if (onMode == null) 0.dp else chipWidth(modeWidth)) +
            actionGap
    val iconActionWidth =
        languageCodeWidth + 48.dp + (if (onMode == null) 0.dp else 48.dp) + actionGap
    val streakWidth =
        if (streak < 2) 0.dp
        else
            nameGap +
                maxOf(
                    48.dp,
                    25.dp +
                        width(
                            streakNumeral(streak),
                            MaterialTheme.typography.titleSmall.copy(
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                        ),
                )
    val full = mode == ImmersionMode.FULL_MESSAGES
    var languageMenu by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        val headerLayout =
            computeConversationHeaderLayout(
                maxWidthDp = maxWidth.value,
                nameWidthDp = nameWidth.value,
                nameFontSizeDp = with(density) { nameStyle.fontSize.toDp().value },
                streak = streak,
                streakWidthDp = streakWidth.value,
                fullActionWidthDp = fullActionWidth.value,
                iconActionWidthDp = iconActionWidth.value,
                hasCallButton = callButton != null,
                overflowActionCount = overflowActionCount,
            )
        val controlLabels = headerLayout.controlLabels
        val secondRow = headerLayout.secondRow
        val showAvatar = headerLayout.showAvatar
        val fullLanguage = controlLabels
        val languageMenuWidth = (maxWidth - 16.dp).coerceIn(200.dp, 340.dp)
        val availableIdentityWidth = headerLayout.availableIdentityWidthDp.dp
        val subtitleStyle = MaterialTheme.typography.labelSmall
        val resolvedSubtitle =
            when {
                subtitle.isNullOrBlank() -> null
                compactSubtitle.isNullOrBlank() -> subtitle
                width(subtitle, subtitleStyle) <= availableIdentityWidth -> subtitle
                else -> compactSubtitle
            }
        val actions: @Composable RowScope.() -> Unit = {
            if (showLanguage)
                Box {
                    HeaderAction(
                        "conversation-language",
                        languageLabel,
                        if (fullLanguage) languageFullLabel else languageCodeLabel,
                        languageChange,
                        languageChange,
                        Icons.Outlined.Translate,
                        false,
                        true,
                        true,
                        if (fullLanguage) languageFullWidth else languageCodeWidth,
                        toggle = false,
                        click = { languageMenu = true },
                    )
                    DropdownMenu(
                        expanded = languageMenu,
                        onDismissRequest = { languageMenu = false },
                        modifier = Modifier.width(languageMenuWidth),
                    ) {
                        Text(
                            languageLabel,
                            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (
                            !languageUsesDefault &&
                                onUseDefaultLanguage != null &&
                                languageDefaultTarget != null
                        ) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(useDefault) },
                                modifier = Modifier.testTag("conversation-language-default"),
                                onClick = {
                                    languageMenu = false
                                    onUseDefaultLanguage()
                                },
                            )
                        }
                        rememberPracticeOptions().targets(languageSource, languageTarget).forEach {
                            language ->
                            LanguageChoiceItem(
                                language,
                                languageTarget,
                                Modifier.testTag("conversation-language-${language.code}"),
                            ) {
                                languageMenu = false
                                if (language.code != languageTarget) onLanguage(language.code)
                            }
                        }
                    }
                }
            HeaderAction(
                "conversation-autoplay",
                autoplayLabel,
                autoplayLabel,
                stringResource(if (autoplay) R.string.settings_on else R.string.settings_off),
                stringResource(
                    if (autoplay) R.string.autoplay_turn_off else R.string.autoplay_turn_on
                ),
                if (autoplay) Icons.AutoMirrored.Outlined.VolumeUp
                else Icons.AutoMirrored.Outlined.VolumeOff,
                autoplay,
                audioAvailable,
                controlLabels,
                chipWidth(autoplayWidth),
                click = onAutoplay,
            )
            if (onMode != null) {
                // Switch the one visible face at the midpoint, keeping the glyph and text legible.
                // Compose duration scale also covers disabled system animations.
                val depth =
                    animateFloatAsState(if (full) 1f else 0f, tween(200), label = "Immersion")
                val deepFace = depth.value >= .5f
                val current = if (full) deep else shallow
                HeaderAction(
                    "conversation-immersion",
                    stringResource(R.string.immersion_mode_title),
                    if (deepFace) deep else shallow,
                    current,
                    stringResource(R.string.chat_switch_mode, if (full) shallow else deep),
                    if (deepFace) Icons.Outlined.Anchor else Icons.Outlined.Waves,
                    full,
                    true,
                    controlLabels,
                    chipWidth(modeWidth),
                    faceAlpha = { .8f + .2f * kotlin.math.abs(2f * depth.value - 1f) },
                    click = onMode,
                )
            }
        }
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = minHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                back()
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(nameGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val identityModifier =
                        if (onIdentityClick != null) {
                            Modifier.weight(1f, fill = false)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = identityClickLabel,
                                    onClick = onIdentityClick,
                                )
                                .testTag("conversation-identity-trigger")
                        } else {
                            Modifier.weight(1f, fill = false)
                        }
                    Row(
                        identityModifier,
                        horizontalArrangement = Arrangement.spacedBy(nameGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showAvatar) ContactAvatar(name, peer, avatarSize)
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(
                                name,
                                Modifier.testTag("conversation-contact"),
                                style = nameStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!resolvedSubtitle.isNullOrBlank()) {
                                Text(
                                    resolvedSubtitle,
                                    Modifier.testTag("conversation-contact-handle"),
                                    style = subtitleStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    ChatStreakBadge(streak, groupStreak, explain = true)
                }
                if (!secondRow) {
                    Spacer(Modifier.width(headerGap))
                    Row(horizontalArrangement = Arrangement.spacedBy(headerGap), content = actions)
                }
                callButton?.invoke()
                overflow()
            }
            if (secondRow)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(headerGap, Alignment.End),
                    content = actions,
                )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HeaderAction(
    tag: String,
    name: String,
    label: String,
    state: String,
    action: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    showLabel: Boolean,
    fullWidth: Dp,
    faceAlpha: () -> Float = { 1f },
    toggle: Boolean = true,
    click: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    val button: @Composable () -> Unit = {
        val base =
            Modifier.width(if (showLabel) fullWidth else 48.dp)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .testTag(tag)
                .semantics {
                    contentDescription = name
                    stateDescription = state
                    if (toggle) onClick(label = action, action = null)
                }
        val interaction =
            if (toggle)
                base.toggleable(value = selected, enabled = enabled, role = Role.Switch) { click() }
            else
                base.clickable(enabled = enabled, role = Role.Button, onClickLabel = action) {
                    click()
                }
        Box(
            interaction,
            contentAlignment = Alignment.Center,
        ) {
            Row(
                Modifier.graphicsLayer { alpha = faceAlpha() }
                    .heightIn(min = if (showLabel) 36.dp else 40.dp)
                    .then(if (showLabel) Modifier.fillMaxWidth() else Modifier.width(40.dp))
                    .background(
                        if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                        CircleShape,
                    )
                    .clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.spacedBy(labelGap, Alignment.CenterHorizontally),
            ) {
                Icon(
                    icon,
                    null,
                    Modifier.size(if (showLabel) iconSize else 24.dp),
                    tint = if (enabled) tint else tint.copy(alpha = .38f),
                )
                if (showLabel)
                    Text(
                        label,
                        Modifier.testTag("$tag-label"),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        color = tint,
                    )
            }
        }
    }
    if (showLabel) button()
    else
        TooltipBox(
            positionProvider =
                TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(action) } },
            state = rememberTooltipState(),
            content = button,
        )
}
