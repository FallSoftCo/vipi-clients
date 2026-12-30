package co.fallsoft.vipi.app

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.resolvePersonalFloorLabel
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.resolveSpeciesDisplayName
import co.fallsoft.vipi.ui.vipiPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO = "hasSeenUpgradeCharacterIntro"
internal const val PREF_COMPLETED_FRESH_V113_ONBOARDING = "completedFreshV113Onboarding"
internal const val PREF_HAD_PRE_V113_INSTALL = "upgradedFromPreV113"

internal fun shouldShowUpgradeCharacterIntro(
    isAuthenticated: Boolean,
    isGuest: Boolean,
    isHomeVisible: Boolean,
    isDeletionActive: Boolean,
    hasCompletedProfile: Boolean,
    hasSeenIntro: Boolean,
    completedFreshV113Onboarding: Boolean,
    isPreV113Upgrade: Boolean,
): Boolean =
    isAuthenticated &&
        !isGuest &&
        isHomeVisible &&
        !isDeletionActive &&
        hasCompletedProfile &&
        !hasSeenIntro &&
        !completedFreshV113Onboarding &&
        isPreV113Upgrade

internal fun detectAndPersistPreV113Upgrade(
    prefs: SharedPreferences,
    isAuthenticated: Boolean,
    isGuest: Boolean,
    storedScreenIsFirstRun: Boolean,
): Boolean {
    if (prefs.getBoolean(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, false)) return false
    if (prefs.getBoolean(PREF_COMPLETED_FRESH_V113_ONBOARDING, false)) return false
    if (prefs.getBoolean(PREF_HAD_PRE_V113_INSTALL, false)) return true
    if (isAuthenticated && !isGuest && !storedScreenIsFirstRun) {
        prefs.edit { putBoolean(PREF_HAD_PRE_V113_INSTALL, true) }
        return true
    }
    return false
}

internal fun markFreshV113OnboardingCompleted(prefs: SharedPreferences) {
    prefs.edit {
        putBoolean(PREF_COMPLETED_FRESH_V113_ONBOARDING, true)
        putBoolean(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, true)
    }
}

internal fun persistUpgradeCharacterIntroSeen(prefs: SharedPreferences) {
    prefs.edit { putBoolean(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, true) }
}

internal fun clearUpgradeCharacterIntroPrefs(prefs: SharedPreferences) {
    prefs.edit {
        remove(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO)
        remove(PREF_COMPLETED_FRESH_V113_ONBOARDING)
        remove(PREF_HAD_PRE_V113_INSTALL)
    }
}

/**
 * Full-screen, one-time introduction for existing signed-in users upgrading from pre-1.1.3. Shows
 * their newly randomized character on an open editorial canvas and explains they can scroll down
 * into Me anytime to customize their look or choose a different character.
 */
@Composable
internal fun UpgradeCharacterIntroSheet(
    mirrorVault: MirrorLocalVault,
    displayName: String? = null,
    onCustomizeInMe: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val personalLabel = remember(displayName) { resolvePersonalFloorLabel(displayName) }
    val hasPersonalName =
        remember(displayName) {
            displayName?.trim()?.removePrefix("@")?.isNotBlank() == true
        }
    val vaultState by mirrorVault.stateFlow.collectAsState()
    val catalog = remember(vaultState.installedPackIds) { mirrorVault.currentCatalog() }
    LaunchedEffect(mirrorVault) {
        if (vaultState.activeIdentity == null) {
            withContext(Dispatchers.IO) { mirrorVault.loadOrDefaultIdentity() }
        }
    }
    val identity =
        remember(vaultState.activeIdentity) {
            vaultState.activeIdentity?.copy(mode = MirrorIdentityMode.AVATAR)
        }
    val waveClips = remember { listOf(MirrorActiveClipInstance(clipId = "wave_hi")) }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Surface(
            color = palette.canvas,
            contentColor = palette.ink,
            modifier = Modifier.fillMaxSize().testTag("upgrade-character-intro-sheet"),
        ) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    palette.practiceFill.copy(alpha = 0.65f),
                                    palette.canvas,
                                    palette.canvas,
                                )
                            )
                        )
                        .safeDrawingPadding()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(0.8f))
                if (identity != null) {
                    MirrorAvatarCanvas(
                        identity = identity,
                        catalog = catalog,
                        surface = MirrorRenderSurface.MIRROR_STUDIO,
                        activeClips = waveClips,
                        stageOptions =
                            MirrorAvatarStageOptions(
                                borderless = true,
                                framing = MirrorFraming.FULL_BODY,
                            ),
                        modifier = Modifier.size(240.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = resolveSpeciesDisplayName(identity.speciesId, catalog),
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.secondary,
                        modifier = Modifier.testTag("upgrade-character-intro-species"),
                    )
                } else {
                    Box(Modifier.size(240.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text =
                        if (hasPersonalName) {
                            stringResource(R.string.upgrade_character_intro_title, personalLabel)
                        } else {
                            "Meet your character"
                        },
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text =
                        if (hasPersonalName) {
                            stringResource(R.string.upgrade_character_intro_body, personalLabel)
                        } else {
                            "Scroll down to your space anytime to customize your look or pick a different character."
                        },
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.secondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.weight(1f))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onCustomizeInMe,
                        shape = RoundedCornerShape(18.dp),
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .testTag("upgrade-character-customize"),
                    ) {
                        Text(
                            text =
                                if (hasPersonalName) {
                                    stringResource(
                                        R.string.upgrade_character_intro_customize,
                                        personalLabel,
                                    )
                                } else {
                                    "Open your space"
                                },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("upgrade-character-looks-good"),
                    ) {
                        Text(
                            text = stringResource(R.string.upgrade_character_intro_looks_good),
                            fontSize = 16.sp,
                            color = palette.secondary,
                        )
                    }
                }
            }
        }
    }
}
