package co.fallsoft.vipi.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.BundledImmersionExample
import co.fallsoft.vipi.immersion.DownloadFailure
import co.fallsoft.vipi.immersion.DownloadPair
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.ui.PrimaryButton
import co.fallsoft.vipi.ui.VipiHaptics

@Composable
internal fun MamboDemoPage(model: VipiModel, onContinue: () -> Unit) {
    val previewGestures = remember { FullMessageGestures() }
    LaunchedEffect(previewGestures) {
        previewGestures.mode = ImmersionMode.FULL_MESSAGES
        previewGestures.held = false
        previewGestures.accessibilityMeaning = false
    }
    DisposableEffect(previewGestures) { onDispose { previewGestures.endTouchHold() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { previewGestures.endTouchHold() }
    Column(
        Modifier.fillMaxSize().fullMessageGestures(previewGestures).padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = stringResource(R.string.mambo_demo_heading),
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier.fillMaxWidth().semantics { heading() }.testTag("mambo-demo-title"),
            )
            BundledImmersionExample(
                source = model.knownLanguage,
                target = model.targetLanguage,
                mode = ImmersionMode.FULL_MESSAGES,
                downloadsEnabled = false,
                gestures = previewGestures,
                showSpeechHelpOnlyAfterTap = true,
                minimalDemo = true,
            )
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.continue_action), onClick = onContinue)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun TourDownloadNetwork(model: VipiModel) {
    val setup = model.tourDownloads
    val view = LocalView.current
    Row(
        Modifier.fillMaxWidth()
            .toggleable(
                value = setup.cellular,
                role = Role.Switch,
                onValueChange = {
                    VipiHaptics.selectionTick(view)
                    setup.allowCellular(it)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Switch(checked = setup.cellular, onCheckedChange = null)
        Text(
            stringResource(R.string.languages_allow_mobile_data),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TourDownloadStatus(model: VipiModel) {
    val setup = model.tourDownloads
    val pair = setup.selected ?: return
    if (pair != DownloadPair(model.knownLanguage, model.targetLanguage)) return
    val state = setup.downloads
    Column(
        Modifier.fillMaxWidth().testTag("mambo-pack-status"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(
                R.string.mambo_pack_title,
                languageName(pair.source),
                languageName(pair.target),
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        if (state.checking || state.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        val message =
            when {
                state.checking -> R.string.languages_checking
                setup.awaitingNetwork &&
                    (state.busy || state.message == DownloadFailure.DOWNLOAD) ->
                    if (setup.cellular) R.string.mambo_waiting_network
                    else R.string.mambo_downloading_wifi
                state.busy -> R.string.languages_downloading
                state.ready -> R.string.languages_ready
                else -> state.message?.label ?: R.string.languages_status_unavailable
            }
        Text(
            if (message == R.string.languages_ready)
                stringResource(message, languageName(pair.source), languageName(pair.target))
            else stringResource(message),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (
            !state.ready &&
                !state.checking &&
                !state.busy &&
                !(setup.awaitingNetwork && state.message == DownloadFailure.DOWNLOAD)
        ) {
            TextButton(onClick = { model.confirmTourLanguages(retry = true) }) {
                Text(stringResource(R.string.try_again))
            }
        }
    }
}
