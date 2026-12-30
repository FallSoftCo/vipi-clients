package co.fallsoft.vipi.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CustomSoundPickerSheet
import co.fallsoft.vipi.chat.CustomSoundSheetScope
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.horizon.PlaceAndRitualsStudioSheet
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.notifications.NotificationSetup
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.ui.vipiPalette
import java.time.LocalTime

internal data class SettingsDashboardUiState(
    val wakeText: String,
    val sleepText: String,
    val quietActive: Boolean,
    val placeName: String,
    val buildingName: String,
    val themeColors: MeThemeResolvedColors,
    val soundPolicy: CustomSoundGlobalPolicy,
    val packCount: Int?,
    val notificationsAllowed: Boolean,
    val showBackup: Boolean,
    val vaultAvailable: Boolean = true,
)

internal data class SettingsDashboardActions(
    val onOpenEtiquette: () -> Unit,
    val onOpenPlace: () -> Unit,
    val onOpenSounds: () -> Unit,
    val onOpenNotifications: () -> Unit,
)

@Composable
internal fun SettingsStudioDashboard(
    model: VipiModel,
    state: SettingsDashboardUiState,
    actions: SettingsDashboardActions,
) {
    val chat = model.chat
    val vaultEnabled = state.vaultAvailable && chat?.streakVault != null
    Box(Modifier.alpha(if (vaultEnabled) 1f else 0.48f)) {
        TuneVipiHeroCard(
            rhythmLabel = "Wake ${state.wakeText} · Sleep ${state.sleepText}",
            quietActive = state.quietActive,
            onClick = { if (vaultEnabled) actions.onOpenEtiquette() },
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ImmersionLensBentoTile(
            mode = model.immersionMode,
            modifier = Modifier.weight(1f),
            onToggle = {
                val next =
                    if (model.immersionMode == ImmersionMode.FULL_MESSAGES) ImmersionMode.NEW_WORD
                    else ImmersionMode.FULL_MESSAGES
                model.selectImmersionMode(next)
            },
        )
        PlaceHorizonBentoTile(
            placeName = state.placeName,
            buildingLabel = state.buildingName,
            skyTop = state.themeColors.horizonSky.skyTop,
            skyHorizon = state.themeColors.horizonSky.skyHorizon,
            modifier = Modifier.weight(1f),
            onClick = actions.onOpenPlace,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).alpha(if (vaultEnabled) 1f else 0.48f)) {
            RhythmStoryBentoTile(
                state.wakeText,
                state.sleepText,
                Modifier.fillMaxWidth(),
                { if (vaultEnabled) actions.onOpenEtiquette() },
            )
        }
        Box(Modifier.weight(1f).alpha(if (vaultEnabled) 1f else 0.48f)) {
            SoundscapesBentoTile(
                state.soundPolicy,
                Modifier.fillMaxWidth(),
                { if (vaultEnabled) actions.onOpenSounds() },
            )
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OfflinePacksBentoTile(state.packCount, Modifier.weight(1f)) {
            model.navigate(Screen.LANGUAGE_DOWNLOAD)
        }
        NotificationsBentoTile(
            allowed = state.notificationsAllowed,
            previewsOn = chat?.notificationPreviews ?: true,
            modifier = Modifier.weight(1f),
            onClick = actions.onOpenNotifications,
        )
    }
    PrivacyVaultBentoCard(showBackup = state.showBackup) { model.navigate(Screen.BACKUP) }
}

@Composable
internal fun SettingsNotificationsPreviewCard(
    model: VipiModel,
    chat: ChatSession,
    switchRow: @Composable (String, Boolean, String, (Boolean) -> Unit) -> Unit,
) {
    val palette = vipiPalette()
    var previewError by remember(chat) { mutableStateOf(false) }
    NotificationSetup(model.notificationPrompts) { title, value, onClick ->
        SettingsAction(title, value = value, action = onClick)
    }
    switchRow(
        stringResource(R.string.settings_message_previews),
        chat.notificationPreviews,
        "settings-message-previews",
    ) { enabled ->
        previewError = runCatching { chat.changeNotificationPreviews(enabled) }.isFailure
    }
    if (previewError) {
        Text(
            stringResource(R.string.settings_save_failed),
            style = MaterialTheme.typography.bodySmall,
            color = palette.failed,
        )
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.subdued,
        border = BorderStroke(1.dp, palette.separator),
        modifier =
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.settings_example),
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondary,
            )
            co.fallsoft.vipi.ui.VipiBrandText(
                if (chat.notificationPreviews) stringResource(R.string.settings_sample_sender)
                else stringResource(R.string.app_brand_name),
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink,
            )
            Text(
                stringResource(
                    if (chat.notificationPreviews) R.string.settings_sample_message
                    else R.string.notification_new_message_body
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
            )
        }
    }
    Text(
        stringResource(R.string.settings_preview_lockscreen),
        style = MaterialTheme.typography.bodySmall,
        color = palette.secondary,
    )
}

internal data class SettingsStudioModalState(
    val showEtiquetteWizard: Boolean = false,
    val showPlaceStudio: Boolean = false,
    val showSoundPicker: Boolean = false,
    val showNotificationsSheet: Boolean = false,
)

internal data class SettingsStudioModalCallbacks(
    val onDismissEtiquette: () -> Unit,
    val onDismissPlace: () -> Unit,
    val onOpenEtiquetteFromPlace: () -> Unit,
    val onDismissSounds: () -> Unit,
    val onDismissNotifications: () -> Unit,
)

@Composable
internal fun SettingsStudioModals(
    model: VipiModel,
    chat: ChatSession?,
    modalState: SettingsStudioModalState,
    callbacks: SettingsStudioModalCallbacks,
    aloneTimeStore: co.fallsoft.vipi.alonetime.AloneTimeLocalStore? = null,
) {
    val showEtiquetteWizard = modalState.showEtiquetteWizard
    val showPlaceStudio = modalState.showPlaceStudio
    val showSoundPicker = modalState.showSoundPicker
    val showNotificationsSheet = modalState.showNotificationsSheet
    val onDismissEtiquette = callbacks.onDismissEtiquette
    val onDismissPlace = callbacks.onDismissPlace
    val onOpenEtiquetteFromPlace = callbacks.onOpenEtiquetteFromPlace
    val onDismissSounds = callbacks.onDismissSounds
    val onDismissNotifications = callbacks.onDismissNotifications
    val palette = vipiPalette()
    val meStore = model.spatialShell.meStore
    val vault = chat?.streakVault
    if (showEtiquetteWizard && chat != null && vault != null) {
        EtiquetteWizardModalSheet(
            chat = chat,
            vault = vault,
            meStore = meStore,
            aloneTimeStore = aloneTimeStore,
            onDismiss = onDismissEtiquette,
        )
    }
    if (showPlaceStudio) {
        val nowMin = LocalTime.now().let { it.hour * 60 + it.minute }
        val isNight =
            nowMin >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
                nowMin < BroadcastsPolicy.MORNING_START_MIN
        PlaceAndRitualsStudioSheet(
            meStore = meStore,
            selfMirrorIdentity = model.spatialShell.mirrorVault.loadOrDefaultIdentity(),
            activeRitualWindow = false,
            isNightRitual = isNight,
            onRoutineScheduleChanged = { wakeMin, sleepMin ->
                chat?.updateLocalRoutineConfig { schedule ->
                    val other = schedule.blocks.filterNot { it.kind == RoutineWindowKind.DOWNTIME }
                    schedule.copy(
                        blocks =
                            other +
                                LocalRoutineBlock(
                                    id = "horizon-sleep",
                                    kind = RoutineWindowKind.DOWNTIME,
                                    zone = VipiTownZone.SLEEPING,
                                    vibe = VipiTownVibe.QUIET,
                                    days = WeekdayMask.ALL_DAYS,
                                    startMin = sleepMin,
                                    endMin = wakeMin,
                                )
                    )
                }
            },
            onOpenRitual = onOpenEtiquetteFromPlace,
            onDismiss = onDismissPlace,
        )
    }
    if (showSoundPicker && chat != null && vault != null) {
        CustomSoundPickerSheet(
            chat = chat,
            vault = vault,
            sheetScope = CustomSoundSheetScope.Personal,
            onDismiss = onDismissSounds,
        )
    }
    if (showNotificationsSheet) {
        Dialog(
            onDismissRequest = onDismissNotifications,
            properties =
                DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
        ) {
            Surface(
                color = palette.canvas,
                contentColor = palette.ink,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                ) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        IconButton(onClick = onDismissNotifications) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cancel_action),
                                tint = palette.ink,
                            )
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        MamboNotificationsPage(model = model, onFinish = onDismissNotifications)
                    }
                }
            }
        }
    }
}
