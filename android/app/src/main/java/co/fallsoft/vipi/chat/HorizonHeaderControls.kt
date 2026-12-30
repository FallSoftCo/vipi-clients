package co.fallsoft.vipi.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.HorizonFloatingCircleButton
import co.fallsoft.vipi.broadcasts.HorizonFloatingIdentityPill
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguagePickerSheet
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.rememberPracticeOptions
import java.util.UUID

/** Floating frosted back circle placed top-left over the chat Horizon-as-Header sky. */
@Composable
internal fun HorizonBackPillButton(onBack: () -> Unit) {
    val backDesc = stringResource(R.string.nav_back)
    HorizonFloatingCircleButton(
        onClick = onBack,
        modifier =
            Modifier.testTag("conversation-back").semantics { contentDescription = backDesc },
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Floating frosted identity pill (`[28dp Avatar] [Display Name]`, plus optional compact subtitle in
 * Group Chat) placed next to the back button on top of the Horizon sky. Designed so `"Maya Chen"`
 * and `"Kyoto Trip"` fit crisply without truncation on narrow 360–375dp/pt phones.
 */
@Composable
internal fun HorizonIdentityPillContent(
    name: String,
    peerId: UUID,
    subtitle: String? = null,
    onClick: (() -> Unit)?,
    clickLabel: String? = null,
    avatar: (@Composable () -> Unit)? = null,
) {
    HorizonFloatingIdentityPill(
        onClick = onClick,
        hasSubtitle = !subtitle.isNullOrBlank(),
        modifier =
            Modifier.testTag("conversation-identity-pill").let { base ->
                if (clickLabel != null) base.semantics { contentDescription = clickLabel } else base
            },
    ) {
        if (avatar != null) avatar()
        else ContactAvatar(name = name, peer = peerId, diameter = 28.dp)
        Column(verticalArrangement = Arrangement.spacedBy((-1).dp)) {
            Text(
                text = name,
                style =
                    MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 17.sp,
                    ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal data class HorizonLanguageControlsState(
    val source: String,
    val target: String,
    val defaultTarget: String?,
    val usesDefault: Boolean,
    val onLanguage: ((String) -> Unit)?,
    val onUseDefaultLanguage: (() -> Unit)?,
)

/** Compact floating language + immersion/mode + autoplay icon controls for the Horizon capsule. */
@Composable
internal fun RowScope.HorizonCompactThreadControls(
    language: HorizonLanguageControlsState,
    mode: ImmersionMode,
    onMode: (() -> Unit)?,
    autoplay: Boolean,
    audioAvailable: Boolean,
    onAutoplay: () -> Unit,
    deepImmersionTooltip: DeepImmersionHeaderTooltipState? = null,
) {
    val languageSource = language.source
    val languageTarget = language.target
    val languageDefaultTarget = language.defaultTarget
    val languageUsesDefault = language.usesDefault
    val onLanguage = language.onLanguage
    val onUseDefaultLanguage = language.onUseDefaultLanguage
    var pickingLanguage by remember { mutableStateOf(false) }
    val langDesc = stringResource(R.string.conversation_language)
    val autoplayDesc = stringResource(R.string.autoplay_label)
    val modeDesc =
        stringResource(
            if (mode == ImmersionMode.FULL_MESSAGES) R.string.immersion_mode_full
            else R.string.immersion_mode_words_short
        )

    if (onLanguage != null) {
        IconButton(
            onClick = { pickingLanguage = true },
            modifier = Modifier.size(32.dp).testTag("conversation-language"),
        ) {
            Text(
                text = languageTarget.uppercase().take(2),
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = langDesc },
            )
        }
    }
    if (onMode != null) {
        androidx.compose.foundation.layout.Box {
            IconButton(
                onClick = {
                    deepImmersionTooltip?.onDismiss?.invoke()
                    onMode()
                },
                modifier = Modifier.size(32.dp).testTag("conversation-immersion-mode"),
            ) {
                Icon(
                    imageVector =
                        if (mode == ImmersionMode.FULL_MESSAGES) Icons.Outlined.Anchor
                        else Icons.Outlined.Waves,
                    contentDescription = modeDesc,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (deepImmersionTooltip != null) {
                DeepImmersionHeaderTooltip(deepImmersionTooltip)
            }
        }
    }
    if (audioAvailable) {
        IconButton(
            onClick = onAutoplay,
            modifier = Modifier.size(32.dp).testTag("conversation-autoplay"),
        ) {
            Icon(
                imageVector =
                    if (autoplay) Icons.AutoMirrored.Outlined.VolumeUp
                    else Icons.AutoMirrored.Outlined.VolumeOff,
                contentDescription = autoplayDesc,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    if (pickingLanguage && onLanguage != null) {
        val useDefaultLabel =
            stringResource(
                R.string.conversation_language_use_default,
                languageDefaultTarget?.let(::languageName).orEmpty(),
            )
        val useDefaultAction =
            !languageUsesDefault && onUseDefaultLanguage != null && languageDefaultTarget != null
        LanguagePickerSheet(
            current = languageTarget,
            options = rememberPracticeOptions().targets(languageSource, languageTarget),
            onDismiss = { pickingLanguage = false },
            onSelect = { selected ->
                pickingLanguage = false
                onLanguage(selected)
            },
            title = stringResource(R.string.conversation_language_change),
            defaultActionLabel = if (useDefaultAction) useDefaultLabel else null,
            defaultActionTag = if (useDefaultAction) "conversation-language-default" else null,
            onSelectDefault =
                if (useDefaultAction) {
                    {
                        pickingLanguage = false
                        onUseDefaultLanguage()
                    }
                } else null,
            rowTestTag = { "conversation-language-${it.code}" },
        )
    }
}

/**
 * Tiny helper wrapper for compact `32dp` call button inside the floating Horizon action capsule.
 */
@Composable
internal fun HorizonCompactActionIconSlot(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.size(32.dp).padding(0.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        content()
    }
}
