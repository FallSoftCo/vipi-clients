package co.fallsoft.vipi.ui

import android.app.Activity
import android.content.ContextWrapper
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import java.util.WeakHashMap

/**
 * Deterministic token-based coordinator preventing status-bar icon luminance races during screen
 * transitions (e.g., `HOME -> CONVERSATION -> HOME` where the departing chat header's `onDispose`
 * fires ~350ms *after* `HOME` has already remounted).
 *
 * The top-most active owner wins; when no owners remain, [defaultLightStatusBars] from the active
 * theme is restored.
 */
internal class StatusBarAppearanceCoordinator(defaultLightStatusBars: Boolean = true) {
    private var defaultLightStatusBars: Boolean = defaultLightStatusBars
    private val activeOwners: LinkedHashMap<Any, Boolean> = LinkedHashMap()

    @Synchronized
    fun updateThemeDefault(lightStatusBars: Boolean): Boolean {
        defaultLightStatusBars = lightStatusBars
        return effectiveLightStatusBarsLocked()
    }

    /**
     * Registers or updates [owner]'s header polarity (`isDarkHeader = true` forces light icons).
     */
    @Synchronized
    fun setOwner(owner: Any, isDarkHeader: Boolean): Boolean {
        activeOwners[owner] = isDarkHeader
        return effectiveLightStatusBarsLocked()
    }

    /** Releases [owner] and returns the status-bar polarity that should now apply. */
    @Synchronized
    fun releaseOwner(owner: Any): Boolean {
        activeOwners.remove(owner)
        return effectiveLightStatusBarsLocked()
    }

    @Synchronized fun effectiveLightStatusBars(): Boolean = effectiveLightStatusBarsLocked()

    private fun effectiveLightStatusBarsLocked(): Boolean {
        var topIsDark: Boolean? = null
        for (value in activeOwners.values) {
            topIsDark = value
        }
        return if (topIsDark != null) !topIsDark else defaultLightStatusBars
    }

    val activeOwnerCount: Int
        @Synchronized get() = activeOwners.size
}

/** Per-[Window] registry keeping [StatusBarAppearanceCoordinator] instances leak-free. */
internal object StatusBarAppearanceRegistry {
    private val byWindow = WeakHashMap<Window, StatusBarAppearanceCoordinator>()

    @Synchronized
    fun forWindow(window: Window): StatusBarAppearanceCoordinator =
        byWindow.getOrPut(window) { StatusBarAppearanceCoordinator() }

    fun apply(window: Window, lightStatusBars: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            lightStatusBars
    }
}

/** Tracks whether a retained spatial shell floor is currently visible and owns window chrome. */
internal val LocalIsActiveSpatialFloor = staticCompositionLocalOf { true }

/**
 * Acquires ownership of the hosting window's status-bar icon polarity for the lifetime of this
 * composable. Releasing during an exit transition never overwrites a newly mounted header's state.
 */
@Composable
internal fun StatusBarHeaderAppearanceEffect(isDarkHeader: Boolean, window: Window? = null) {
    if (!LocalIsActiveSpatialFloor.current) return
    val view = LocalView.current
    val resolvedWindow =
        window
            ?: remember(view) {
                (view.parent as? DialogWindowProvider)?.window
                    ?: generateSequence(view.context) { context ->
                            (context as? ContextWrapper)?.baseContext?.takeIf { it !== context }
                        }
                        .filterIsInstance<Activity>()
                        .firstOrNull()
                        ?.window
            }
    val ownerToken = remember(resolvedWindow) { Any() }

    SideEffect {
        resolvedWindow?.let { win ->
            val lightIcons =
                StatusBarAppearanceRegistry.forWindow(win).setOwner(ownerToken, isDarkHeader)
            StatusBarAppearanceRegistry.apply(win, lightIcons)
        }
    }
    DisposableEffect(resolvedWindow, ownerToken) {
        onDispose {
            resolvedWindow?.let { win ->
                val lightIcons = StatusBarAppearanceRegistry.forWindow(win).releaseOwner(ownerToken)
                StatusBarAppearanceRegistry.apply(win, lightIcons)
            }
        }
    }
}
