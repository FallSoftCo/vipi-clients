package co.fallsoft.vipi.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic unit tests for [StatusBarAppearanceCoordinator] covering the exact `HOME ->
 * CONVERSATION -> HOME` disposal race, theme recomposition, and Floor 1 light/dark skies.
 */
class StatusBarAppearanceCoordinatorTest {

    @Test
    fun `popping conversation back to home never flips status bar icons dark when dispose fires after remount`() {
        val coordinator = StatusBarAppearanceCoordinator(defaultLightStatusBars = true)
        val home1 = Any()
        val conv = Any()
        val home2 = Any()

        // Light-mode HOME mounts full-bleed Horizon -> light (white) icons requested (false).
        assertFalse(coordinator.setOwner(home1, isDarkHeader = true))
        assertEquals(1, coordinator.activeOwnerCount)

        // User pushes CONVERSATION -> chat Horizon also requests light icons.
        assertFalse(coordinator.setOwner(conv, isDarkHeader = true))
        // HOME1 unmounts behind CONVERSATION.
        assertFalse(coordinator.releaseOwner(home1))
        assertEquals(1, coordinator.activeOwnerCount)

        // User pops back to HOME -> HOME2 mounts BEFORE CONVERSATION's exit transition finishes.
        assertFalse(coordinator.setOwner(home2, isDarkHeader = true))
        assertEquals(2, coordinator.activeOwnerCount)

        // ~350ms later, CONVERSATION's DisposableEffect.onDispose finally fires!
        // Because HOME2 is still mounted, status-bar icons MUST stay light (false).
        assertFalse(coordinator.releaseOwner(conv))
        assertEquals(1, coordinator.activeOwnerCount)

        // Navigating HOME -> SETTINGS releases the last owner and restores Light Mode dark icons.
        assertTrue(coordinator.releaseOwner(home2))
        assertEquals(0, coordinator.activeOwnerCount)
    }

    @Test
    fun `theme recomposition does not clobber active dark horizon header`() {
        val coordinator = StatusBarAppearanceCoordinator(defaultLightStatusBars = true)
        val home = Any()

        assertFalse(coordinator.setOwner(home, isDarkHeader = true))
        // VipiTheme recomposes in Light Mode while HOME is mounted.
        assertFalse(coordinator.updateThemeDefault(lightStatusBars = true))
        // Switching to Dark Mode theme while HOME is mounted, then navigating to SETTINGS.
        assertFalse(coordinator.updateThemeDefault(lightStatusBars = false))
        assertFalse(coordinator.releaseOwner(home))
        assertEquals(0, coordinator.activeOwnerCount)
    }

    @Test
    fun `top-most owner wins when Floor 1 daytime light sky overlays Dark Mode Home`() {
        val coordinator = StatusBarAppearanceCoordinator(defaultLightStatusBars = false)
        val home = Any()
        val floor1 = Any()

        assertFalse(coordinator.setOwner(home, isDarkHeader = true))
        // Daytime Floor 1 opens with a light sky -> dark icons (true).
        assertTrue(coordinator.setOwner(floor1, isDarkHeader = false))
        // Time-of-day updates Floor 1 to night sky -> light icons (false).
        assertFalse(coordinator.setOwner(floor1, isDarkHeader = true))
        // Back to daytime -> dark icons (true).
        assertTrue(coordinator.setOwner(floor1, isDarkHeader = false))
        // Closing Floor 1 exposes Home again -> light icons (false).
        assertFalse(coordinator.releaseOwner(floor1))
        assertFalse(coordinator.releaseOwner(home))
    }

    @Test
    fun `releasing unknown owner is idempotent`() {
        val coordinator = StatusBarAppearanceCoordinator(defaultLightStatusBars = true)
        assertTrue(coordinator.releaseOwner(Any()))
        assertEquals(0, coordinator.activeOwnerCount)
    }
}
