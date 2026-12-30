package co.fallsoft.vipi.immersion

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.hasGoogleOfflineVoice
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Watches for a newly installed Vipi neural voice or a newly installed Google offline TTS voice
 * (after returning from speech settings) and seamlessly hot-reloads [speech] onto the better voice.
 */
@Composable
internal fun RememberNeuralVoiceHotReload(
    target: String,
    speech: SpeechPlayback,
    warmups: Map<String, String>,
) {
    val context = LocalContext.current.applicationContext
    val revision = NeuralVoiceStore.revision
    val humanRevision = NativePronunciationStore.revision
    LaunchedEffect(revision, target, speech, speech.needsBetterVoice) {
        if (speech.needsBetterVoice && NeuralVoiceStore.isInstalled(context, target)) {
            withContext(Dispatchers.Main.immediate) { speech.reloadVoice(warmups) }
        }
    }
    LaunchedEffect(humanRevision, target, speech, speech.state) {
        if (
            speech.state == co.fallsoft.vipi.speech.SpeechState.UNAVAILABLE &&
                withContext(Dispatchers.IO) {
                    NativePronunciationStore.isAnyCoreInstalled(context, target)
                }
        ) {
            withContext(Dispatchers.Main.immediate) { speech.prepare(warmups) }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycle, target, speech) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && speech.needsBetterVoice) {
                scope.launch {
                    val upgraded =
                        withContext(Dispatchers.IO) {
                            NeuralVoiceStore.isInstalled(context, target) ||
                                hasGoogleOfflineVoice(context, target)
                        }
                    if (upgraded && speech.needsBetterVoice) {
                        speech.reloadVoice(warmups)
                    }
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

internal fun hasConversationVoiceUpgradeBanner(
    context: Context,
    target: String,
    speech: SpeechPlayback,
    downloadsEnabled: Boolean,
): Boolean {
    if (!downloadsEnabled) return false
    // Subscribe Compose callers to store updates.
    NeuralVoiceStore.revision
    val spec = NeuralVoiceCatalog.forLanguage(target)
    return if (spec != null) {
        val state = NeuralVoiceStore.stateFor(context, target)
        state is NeuralVoiceState.Downloading ||
            (speech.needsBetterVoice && state !is NeuralVoiceState.Installed)
    } else {
        speech.needsBetterVoice
    }
}

internal sealed interface VoiceBannerKind {
    data class Downloading(val percent: Int) : VoiceBannerKind

    data object Retry : VoiceBannerKind

    data class Download(val megabytes: Int) : VoiceBannerKind

    data object GoogleInstall : VoiceBannerKind
}

internal fun resolveVoiceBannerKind(
    downloadsEnabled: Boolean,
    needsBetterVoice: Boolean,
    catalogApproxMb: Int?,
    neuralState: NeuralVoiceState,
): VoiceBannerKind? {
    if (!downloadsEnabled) return null
    return if (catalogApproxMb != null) {
        when {
            neuralState is NeuralVoiceState.Downloading ->
                VoiceBannerKind.Downloading((neuralState.progress * 100f).toInt().coerceIn(0, 100))
            needsBetterVoice && neuralState is NeuralVoiceState.Failed -> VoiceBannerKind.Retry
            needsBetterVoice && neuralState is NeuralVoiceState.Idle ->
                VoiceBannerKind.Download(catalogApproxMb)
            else -> null
        }
    } else if (needsBetterVoice) {
        VoiceBannerKind.GoogleInstall
    } else {
        null
    }
}

internal fun shouldShowFloatingNaturalVoicePill(
    banner: VoiceBannerKind?,
    dismissed: Boolean,
    suppressedByOverlay: Boolean,
    imeVisible: Boolean = false,
): Boolean {
    if (suppressedByOverlay || imeVisible || banner == null) return false
    return !dismissed || banner is VoiceBannerKind.Downloading
}

internal fun shouldShowConversationVoiceUpgradeBanner(
    banner: VoiceBannerKind?,
    suppressed: Boolean = false,
    imeVisible: Boolean = false,
): Boolean = !suppressed && !imeVisible && banner != null

@Composable
internal fun rememberFloatingNaturalVoicePillVisible(
    target: String,
    speech: SpeechPlayback,
    downloadsEnabled: Boolean,
    suppressed: Boolean,
    imeVisible: Boolean,
): Boolean {
    val context = LocalContext.current
    NeuralVoiceStore.revision
    val spec = NeuralVoiceCatalog.forLanguage(target)
    val neuralState =
        if (spec != null) NeuralVoiceStore.stateFor(context, target) else NeuralVoiceState.Idle
    val activeBanner =
        resolveVoiceBannerKind(
            downloadsEnabled = downloadsEnabled,
            needsBetterVoice = speech.needsBetterVoice,
            catalogApproxMb = spec?.approximateMegabytes,
            neuralState = neuralState,
        )
    return shouldShowFloatingNaturalVoicePill(
        banner = activeBanner,
        dismissed = false,
        suppressedByOverlay = suppressed,
        imeVisible = imeVisible,
    )
}

/**
 * Compact `44dp` frosted trailing icon-first circle surfaced unobtrusively above the composer
 * (never a wide text pill or inside the bottom toolbar) so natural-voice install/retry stays one
 * tap away without cluttering the chat screen.
 */
@Composable
internal fun FloatingNaturalVoicePill(
    target: String,
    speech: SpeechPlayback,
    downloadsEnabled: Boolean = true,
    suppressed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val motionEnabled = rememberVipiMotionEnabled()
    NeuralVoiceStore.revision
    val spec = NeuralVoiceCatalog.forLanguage(target)
    val neuralState =
        if (spec != null) NeuralVoiceStore.stateFor(context, target) else NeuralVoiceState.Idle
    val activeBanner =
        resolveVoiceBannerKind(
            downloadsEnabled = downloadsEnabled,
            needsBetterVoice = speech.needsBetterVoice,
            catalogApproxMb = spec?.approximateMegabytes,
            neuralState = neuralState,
        )
    var dismissed by rememberSaveable(target) { mutableStateOf(false) }
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeOpen by
        remember(imeInsets, density) { derivedStateOf { imeInsets.getBottom(density) > 0 } }
    val visible =
        shouldShowFloatingNaturalVoicePill(
            activeBanner,
            dismissed,
            suppressed,
            imeVisible = imeOpen,
        )
    var lastBanner by remember(target) { mutableStateOf<VoiceBannerKind?>(activeBanner) }
    if (activeBanner != null) lastBanner = activeBanner
    val name = languageName(target)

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        val banner = activeBanner ?: lastBanner ?: return@AnimatedVisibility
        val isDownloading = banner is VoiceBannerKind.Downloading
        val tag =
            when (banner) {
                is VoiceBannerKind.Downloading -> "voice-upgrade-downloading"
                VoiceBannerKind.Retry -> "voice-upgrade-retry"
                is VoiceBannerKind.Download -> "voice-upgrade-download"
                VoiceBannerKind.GoogleInstall -> "voice-upgrade-google"
            }
        val label =
            when (banner) {
                is VoiceBannerKind.Downloading ->
                    stringResource(R.string.speech_neural_downloading, name, banner.percent)
                VoiceBannerKind.Retry -> stringResource(R.string.speech_neural_retry_action, name)
                is VoiceBannerKind.Download ->
                    stringResource(R.string.speech_neural_download_action, name, banner.megabytes)
                VoiceBannerKind.GoogleInstall ->
                    stringResource(R.string.speech_google_voice_install_action, name)
            }
        val onTap: () -> Unit = {
            when (banner) {
                is VoiceBannerKind.Downloading -> Unit
                VoiceBannerKind.Retry,
                is VoiceBannerKind.Download ->
                    NeuralVoiceStore.startDownload(context, target, allowCellular = true)
                VoiceBannerKind.GoogleInstall -> openGoogleVoiceInstaller(context)
            }
        }
        val isRetry = banner is VoiceBannerKind.Retry
        val tint =
            if (isRetry) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        val badgeColor =
            if (isRetry) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                contentColor = tint,
                shadowElevation = 5.dp,
                border = BorderStroke(1.25.dp, badgeColor.copy(alpha = 0.65f)),
                modifier = Modifier.size(44.dp).testTag("floating-natural-voice-pill"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.clip(CircleShape)
                            .semantics {
                                role = Role.Button
                                contentDescription = label
                            }
                            .clickable(
                                enabled = !isDownloading,
                                role = Role.Button,
                                onClick = onTap,
                            )
                            .testTag(tag),
                ) {
                    if (isDownloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = tint,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (!isDownloading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-3).dp)
                            .size(18.dp)
                            .background(badgeColor, CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                            .testTag("floating-natural-voice-badge"),
                ) {
                    Icon(
                        imageVector =
                            if (isRetry) Icons.Rounded.PriorityHigh
                            else Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConversationVoiceUpgradeBanner(
    target: String,
    speech: SpeechPlayback,
    compact: Boolean,
    downloadsEnabled: Boolean = true,
    suppressed: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeOpen by
        remember(imeInsets, density) { derivedStateOf { imeInsets.getBottom(density) > 0 } }
    val motionEnabled = rememberVipiMotionEnabled()
    NeuralVoiceStore.revision
    val spec = NeuralVoiceCatalog.forLanguage(target)
    val name = languageName(target)
    val activeBanner: VoiceBannerKind? =
        if (!downloadsEnabled) null
        else if (spec != null) {
            val state = NeuralVoiceStore.stateFor(context, target)
            when {
                state is NeuralVoiceState.Downloading ->
                    VoiceBannerKind.Downloading((state.progress * 100f).toInt().coerceIn(0, 100))
                speech.needsBetterVoice && state is NeuralVoiceState.Failed -> VoiceBannerKind.Retry
                speech.needsBetterVoice && state is NeuralVoiceState.Idle ->
                    VoiceBannerKind.Download(spec.approximateMegabytes)
                else -> null
            }
        } else if (speech.needsBetterVoice) {
            VoiceBannerKind.GoogleInstall
        } else {
            null
        }
    var lastBanner by remember(target) { mutableStateOf<VoiceBannerKind?>(activeBanner) }
    if (activeBanner != null) lastBanner = activeBanner
    val shownBanner = activeBanner ?: lastBanner
    AnimatedVisibility(
        visible = shouldShowConversationVoiceUpgradeBanner(activeBanner, suppressed, imeOpen),
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        when (val banner = shownBanner) {
            is VoiceBannerKind.Downloading ->
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = if (compact) 2.dp else 6.dp)
                        .testTag("voice-upgrade-downloading"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.speech_neural_downloading, name, banner.percent),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            VoiceBannerKind.Retry ->
                TextButton(
                    onClick = {
                        NeuralVoiceStore.startDownload(context, target, allowCellular = true)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp).testTag("voice-upgrade-retry"),
                ) {
                    Text(
                        stringResource(R.string.speech_neural_retry_action, name),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            is VoiceBannerKind.Download ->
                TextButton(
                    onClick = {
                        NeuralVoiceStore.startDownload(context, target, allowCellular = true)
                    },
                    modifier =
                        Modifier.padding(horizontal = 8.dp).testTag("voice-upgrade-download"),
                ) {
                    Text(
                        stringResource(
                            R.string.speech_neural_download_action,
                            name,
                            banner.megabytes,
                        )
                    )
                }
            VoiceBannerKind.GoogleInstall ->
                TextButton(
                    onClick = { openGoogleVoiceInstaller(context) },
                    modifier = Modifier.padding(horizontal = 8.dp).testTag("voice-upgrade-google"),
                ) {
                    Text(stringResource(R.string.speech_google_voice_install_action, name))
                }
            null -> Unit
        }
    }
}

@Composable
internal fun NeuralVoiceSettingsCard(target: String) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val googleOffline by
        produceState<Boolean?>(initialValue = null, key1 = target, key2 = resumeTick) {
            value = withContext(Dispatchers.IO) { hasGoogleOfflineVoice(app, target) }
        }
    NeuralVoiceStore.revision
    val spec = NeuralVoiceCatalog.forLanguage(target)
    val state = if (spec != null) NeuralVoiceStore.stateFor(app, target) else NeuralVoiceState.Idle
    val name = languageName(target)
    val hasGoogleReady = googleOffline == true
    val hasNeuralInstalled = state is NeuralVoiceState.Installed
    val ready = hasGoogleReady || hasNeuralInstalled

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().testTag("neural-voice-settings-card"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.RecordVoiceOver,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.speech_neural_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                    val summary =
                        when {
                            state is NeuralVoiceState.Downloading -> {
                                val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
                                stringResource(R.string.speech_neural_downloading, name, pct)
                            }
                            hasGoogleReady ->
                                stringResource(R.string.speech_neural_google_ready, name)
                            hasNeuralInstalled -> stringResource(R.string.speech_neural_ready, name)
                            spec != null ->
                                stringResource(
                                    R.string.speech_neural_prompt,
                                    name,
                                    spec.approximateMegabytes,
                                )
                            else -> stringResource(R.string.speech_google_voice_prompt, name)
                        }
                    Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                state is NeuralVoiceState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                !hasGoogleReady && spec != null && !hasNeuralInstalled -> {
                    Button(
                        onClick = {
                            NeuralVoiceStore.startDownload(app, target, allowCellular = true)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text =
                                if (state is NeuralVoiceState.Failed)
                                    stringResource(R.string.speech_neural_retry_action, name)
                                else
                                    stringResource(
                                        R.string.speech_neural_download_action,
                                        name,
                                        spec.approximateMegabytes,
                                    ),
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (NeuralVoiceStore.hasGoogleTtsEngine(app)) {
                        TextButton(onClick = { openGoogleVoiceInstaller(context) }) {
                            Text(stringResource(R.string.speech_google_voice_install_action, name))
                        }
                    }
                }
                !hasGoogleReady && spec == null -> {
                    Button(
                        onClick = { openGoogleVoiceInstaller(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.speech_google_voice_install_action, name))
                    }
                }
            }
            if (hasNeuralInstalled) {
                TextButton(onClick = { scope.launch { NeuralVoiceStore.remove(app, target) } }) {
                    Text(
                        stringResource(R.string.speech_neural_remove_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun openGoogleVoiceInstaller(context: Context) {
    val primary = NeuralVoiceStore.googleVoiceInstallIntent(context)
    if (runCatching { context.startActivity(primary) }.isFailure) {
        runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
    }
}
