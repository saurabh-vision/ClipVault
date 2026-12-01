package com.clipvault.app

import com.clipvault.app.ui.navigation.BottomNavItem
import com.clipvault.app.ui.navigation.NavDestination
import com.clipvault.app.ui.navigation.isTopLevelRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for pure navigation routing logic and top-level tab definitions.
 */
class NavigationLogicTest {

    @Test
    fun isTopLevelRoute_forTopLevelDestinations_returnsTrue() {
        val topLevelRoutes = listOf(
            NavDestination.Clips::class.qualifiedName,
            NavDestination.Vault::class.qualifiedName,
            NavDestination.Templates::class.qualifiedName,
            NavDestination.Settings::class.qualifiedName,
            "com.clipvault.app.ui.navigation.NavDestination.Clips",
            "Clips",
            "Vault",
            "Templates",
            "Settings",
        )

        for (route in topLevelRoutes) {
            assertTrue("Expected route $route to be top-level", isTopLevelRoute(route))
        }
    }

    @Test
    fun isTopLevelRoute_forSecondaryDestinations_returnsFalse() {
        val secondaryRoutes = listOf(
            NavDestination.Generator::class.qualifiedName,
            NavDestination.Folders::class.qualifiedName,
            NavDestination.Stats::class.qualifiedName,
            NavDestination.Scan::class.qualifiedName,
            NavDestination.Support::class.qualifiedName,
            NavDestination.About::class.qualifiedName,
            NavDestination.ThemePreview::class.qualifiedName,
            null,
            "",
            "RandomRoute",
        )

        for (route in secondaryRoutes) {
            assertFalse("Expected route $route not to be top-level", isTopLevelRoute(route))
        }
    }

    @Test
    fun bottomNavItem_containsExactlyFourMainDestinations() {
        assertEquals(4, BottomNavItem.entries.size)
        assertEquals(NavDestination.Clips, BottomNavItem.CLIPS.destination)
        assertEquals(NavDestination.Vault, BottomNavItem.VAULT.destination)
        assertEquals(NavDestination.Templates, BottomNavItem.TEMPLATES.destination)
        assertEquals(NavDestination.Settings, BottomNavItem.SETTINGS.destination)
    }
}

