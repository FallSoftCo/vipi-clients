package co.fallsoft.vipi.chat

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.broadcasts.HorizonFloatingCircleButton
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.LivingHorizonActions
import co.fallsoft.vipi.horizon.LivingHorizonCanvas
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.PlaceStudioVibe
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import kotlin.math.roundToInt

/**
 * Pure deterministic policy for the full-bleed Floor `0` Home **Horizon-as-Header** stage and the
 * removal of the global practice language switcher from Home & Settings.
 */
internal object HomeHorizonHeaderPolicy {
    const val HEADER_CONTENT_HEIGHT_PT: Float = 136f
    const val HEADER_SCRIM_HEIGHT_PT: Float = 48f
    const val HEADER_SCRIM_TOP_ALPHA: Float = 0.30f
    const val HEADER_PILL_SURFACE_ALPHA: Float = 0.88f
    const val DARK_SKY_LUMINANCE_THRESHOLD: Float = 0.45f
    const val SHOW_GLOBAL_LANGUAGE_PICKER: Boolean = false

    /**
     * Selects crisp light status-bar icons on dark skies, Dark Mode, or landscape (where tall
     * buildings frame the status bar flanks), and dark icons on bright daytime Light Mode skies
     * (avoiding `2.46:1` washed-out white icons over pale `#D7E5E3` morning/midday sky).
     */
    fun shouldUseDarkStatusBarHeader(
        darkTheme: Boolean,
        skyZenithLuminance: Float,
        isLandscape: Boolean,
    ): Boolean = darkTheme || isLandscape || skyZenithLuminance < DARK_SKY_LUMINANCE_THRESHOLD

    fun topScrimAlpha(isDarkHeader: Boolean): Float =
        if (isDarkHeader) HEADER_SCRIM_TOP_ALPHA else 0f

    fun shouldShowGlobalLanguagePicker(): Boolean = SHOW_GLOBAL_LANGUAGE_PICKER

    fun shouldShowSettingsGlobalLanguageValue(): Boolean = SHOW_GLOBAL_LANGUAGE_PICKER

    fun shouldUseFullBleedHeader(
        spatialActive: Boolean,
        searchActive: Boolean,
        selectMode: Boolean,
    ): Boolean = spatialActive && !searchActive && !selectMode

    /**
     * Suppresses the `64dp` fallback [ChatsHeader] while typing in the spatial Omnibar on compact
     * landscape phones (`screenHeightDp < 480`) with the IME visible, preventing `Scaffold` from
     * slicing the wordmark and profile pill to a `~17px` sliver behind `Save to Me` + Omnibar.
     */
    fun shouldShowFallbackHeader(
        spatialActive: Boolean,
        searchActive: Boolean,
        compactLandscape: Boolean,
        imeVisible: Boolean,
    ): Boolean = !(spatialActive && searchActive && compactLandscape && imeVisible)

    /**
     * In spatial Omnibar mode (`suppressTopSearchButton = true`), there is no top close button, so
     * search activity MUST track [searchQuery] alone — preventing `searchOpen` from getting
     * permanently stuck `true` after navigating away and clearing the Omnibar.
     */
    fun isSearchActive(
        spatialActive: Boolean,
        searchOpen: Boolean,
        searchQuery: String,
    ): Boolean =
        if (spatialActive) searchQuery.isNotEmpty() else (searchOpen || searchQuery.isNotEmpty())

    /** Ensures floating wordmark / avatar / compose pill taps NEVER leak into Horizon expansion. */
    fun shouldExpandFromTap(hitFloatingChrome: Boolean): Boolean = !hitFloatingChrome

    /**
     * Stateful tracker for vertical pull-down drags on Floor `0` [HomeHorizonHeader] so reversing a
     * pull back to or past `0dp` emits `0` once instead of freezing at the last positive offset.
     */
    class PullStateTracker {
        var pullPx: Float = 0f
            private set

        var hadPositivePull: Boolean = false
            private set

        fun reset() {
            pullPx = 0f
            hadPositivePull = false
        }

        fun onDragDelta(dragAmountPx: Float, density: Float): Int? {
            if (!dragAmountPx.isFinite()) return null
            val safeDensity = if (density.isFinite() && density > 0f) density else 1f
            pullPx += dragAmountPx
            return when {
                pullPx > 0f -> {
                    hadPositivePull = true
                    (pullPx / safeDensity).roundToInt()
                }
                hadPositivePull -> {
                    pullPx = 0f
                    hadPositivePull = false
                    0
                }
                else -> {
                    pullPx = 0f
                    null
                }
            }
        }
    }
}

/**
 * Unified full-bleed **Horizon-as-Header** stage for Floor `0` Home:
 * - Sky extends edge-to-edge behind `WindowInsets.statusBars` with zero solid bar or rounded card.
 * - `136dp` unobstructed content stage below the status-bar inset (plus subtle top scrim).
 * - Floating frosted warm-paper/glass `vipi?` wordmark pill (top-left) and circular
 *   Profile/Settings avatar pill (top-right) consume their own touches cleanly so taps NEVER leak
 *   into Horizon.
 * - Vertical pull-down on the header smoothly ascends `0 -> +0.5 -> +1`, while horizontal drags pan
 *   the 360° wrap-around promenade.
 */
@Composable
internal fun HomeHorizonHeader(
    model: VipiModel,
    state: LivingHorizonUiState,
    actions: LivingHorizonActions,
    onOpenSettings: () -> Unit,
    onOpenPlaceAndRituals: () -> Unit = {},
    onPullChanged: (Int) -> Unit,
    onPullRelease: (Int) -> Unit,
    onPullCancel: () -> Unit,
    modifier: Modifier = Modifier,
    belowHeaderSlot: @Composable () -> Unit = {},
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val palette = vipiPalette()
    val darkTheme = palette.canvas.luminance() < 0.5f
    val skyWash =
        remember(
            state.localMinuteOfDay,
            darkTheme,
            state.aloneTimeActive,
            state.activeRitualWindow,
        ) {
            HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay = state.localMinuteOfDay,
                darkTheme = darkTheme,
                aloneTimeActive = state.aloneTimeActive,
                activeRitualWindow = state.activeRitualWindow,
            )
        }
    val isDarkHeader =
        HomeHorizonHeaderPolicy.shouldUseDarkStatusBarHeader(
            darkTheme = darkTheme,
            skyZenithLuminance = Color(skyWash.zenithArgb).luminance(),
            isLandscape = isLandscape,
        )
    val scrimAlpha = HomeHorizonHeaderPolicy.topScrimAlpha(isDarkHeader)
    val statusBarTopDp =
        with(density) { WindowInsets.safeDrawing.only(WindowInsetsSides.Top).getTop(this).toDp() }
    val totalHeightDp = statusBarTopDp + HomeHorizonHeaderPolicy.HEADER_CONTENT_HEIGHT_PT.dp
    val totalHeightPt = totalHeightDp.value
    val chatsLabel = stringResource(R.string.nav_chats)
    val settingsLabel = stringResource(R.string.nav_settings)

    StatusBarHeaderAppearanceEffect(isDarkHeader = isDarkHeader)

    val safeActions =
        remember(actions) {
            actions.copy(
                onCanvasTapped = {
                    if (HomeHorizonHeaderPolicy.shouldExpandFromTap(hitFloatingChrome = false)) {
                        actions.onToggleHorizonStage()
                    }
                }
            )
        }

    Column(
        modifier =
            modifier.fillMaxWidth().testTag("spatial-floor0-horizon-band").pointerInput(
                onPullChanged,
                onPullRelease,
                onPullCancel,
            ) {
                val tracker = HomeHorizonHeaderPolicy.PullStateTracker()
                detectVerticalDragGestures(
                    onDragStart = { tracker.reset() },
                    onVerticalDrag = { change, dragAmount ->
                        val emitPt = tracker.onDragDelta(dragAmount, density.density)
                        if (emitPt != null) {
                            change.consume()
                            onPullChanged(emitPt)
                        }
                    },
                    onDragEnd = {
                        val pt = tracker.pullPx.toDp().value.roundToInt()
                        onPullRelease(pt)
                        tracker.reset()
                    },
                    onDragCancel = {
                        onPullCancel()
                        tracker.reset()
                    },
                )
            }
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(totalHeightDp)) {
            val canvasState =
                remember(state, totalHeightPt) {
                    state.copy(
                        expandFraction = 0f,
                        fullFillHeightDp = totalHeightPt,
                        fixedHeightPt = totalHeightPt,
                        enableWrapAroundPan = true,
                    )
                }
            LivingHorizonCanvas(state = canvasState, actions = safeActions)
            if (scrimAlpha > 0f) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(
                                statusBarTopDp + HomeHorizonHeaderPolicy.HEADER_SCRIM_HEIGHT_PT.dp
                            )
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors =
                                        listOf(
                                            Color.Black.copy(alpha = scrimAlpha),
                                            Color.Transparent,
                                        )
                                )
                            )
                )
            }
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeFloatingPlaceSkyPill(
                    onClick = onOpenPlaceAndRituals,
                    chatsLabel = chatsLabel,
                )
                Spacer(modifier = Modifier.weight(1f))
                HorizonFloatingCircleButton(
                    onClick = onOpenSettings,
                    modifier =
                        Modifier.testTag("inbox-settings-button").semantics {
                            contentDescription = settingsLabel
                        },
                ) {
                    val profile = model.chat?.profile
                    if (profile != null) {
                        ContactAvatar(
                            name = profile.displayName.ifBlank { profile.username },
                            peer = profile.id,
                            diameter = 28.dp,
                        )
                    } else {
                        Icon(
                            Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(0.75.dp)
                        .align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.12f))
            )
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            belowHeaderSlot()
        }
    }
}

@Composable
private fun HomeFloatingPlaceSkyPill(
    onClick: () -> Unit,
    chatsLabel: String,
) {
    val view = LocalView.current
    val meStore = MeSpaceStore.activeInstanceOrNull()
    val rhythm = meStore?.horizonRhythm ?: MeHorizonRhythmConfig()
    val vibe = remember(rhythm) { PlaceStudioVibe.fromConfig(rhythm) }
    val placeLabel =
        remember(meStore?.horizonRhythm, meStore?.activeDailyOverride) {
            meStore?.effectiveHorizonPlaceDisplayName()
        }
    val vibeLabel = stringResource(vibe.labelRes)
    val displayText = if (!placeLabel.isNullOrBlank()) placeLabel else vibeLabel
    val a11yLabel = stringResource(R.string.home_place_pill_a11y, displayText, chatsLabel)
    val pillColor =
        MaterialTheme.colorScheme.surface.copy(
            alpha = HomeHorizonHeaderPolicy.HEADER_PILL_SURFACE_ALPHA
        )
    Box(
        modifier =
            Modifier.heightIn(min = 48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        VipiHaptics.selectionTick(view)
                        onClick()
                    },
                )
                .testTag("inbox-wordmark")
                .semantics {
                    contentDescription = a11yLabel
                    role = Role.Button
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        Surface(
            shape = RoundedCornerShape(19.dp),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.50f)),
            modifier = Modifier.height(38.dp).widthIn(max = 200.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = vibe.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = displayText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
