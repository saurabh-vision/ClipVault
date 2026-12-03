package com.clipvault.app.ui.navigation

import android.os.Build
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.defaultAccentSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationHelpersTest {

    @Test
    fun bottomNav_hasExactlyFourTabsInExpectedOrder() {
        val tabs = BottomNavItem.entries
        assertEquals(4, tabs.size)
        assertEquals(BottomNavItem.CLIPS, tabs[0])
        assertEquals(BottomNavItem.TEMPLATES, tabs[1])
        assertEquals(BottomNavItem.VAULT, tabs[2])
        assertEquals(BottomNavItem.SETTINGS, tabs[3])
    }

    @Test
    fun resolveBottomNavItemForRoute_mapsTopLevelRoutesAccurately() {
        assertEquals(
            BottomNavItem.CLIPS,
            NavigationHelpers.resolveBottomNavItemForRoute("com.clipvault.app.ui.navigation.NavDestination.Clips"),
        )
        assertEquals(
            BottomNavItem.TEMPLATES,
            NavigationHelpers.resolveBottomNavItemForRoute("com.clipvault.app.ui.navigation.NavDestination.Templates"),
        )
        assertEquals(
            BottomNavItem.VAULT,
            NavigationHelpers.resolveBottomNavItemForRoute("com.clipvault.app.ui.navigation.NavDestination.Vault"),
        )
        assertEquals(
            BottomNavItem.SETTINGS,
            NavigationHelpers.resolveBottomNavItemForRoute("com.clipvault.app.ui.navigation.NavDestination.Settings"),
        )
        assertNull(NavigationHelpers.resolveBottomNavItemForRoute("com.clipvault.app.ui.navigation.NavDestination.More"))
        assertNull(NavigationHelpers.resolveBottomNavItemForRoute(null))
    }

    @Test
    fun shouldReturnToClipsOnBack_returnsTrueOnlyOnNonClipsTabRoots() {
        assertFalse(
            NavigationHelpers.shouldReturnToClipsOnBack("com.clipvault.app.ui.navigation.NavDestination.Clips"),
        )
        assertTrue(
            NavigationHelpers.shouldReturnToClipsOnBack("com.clipvault.app.ui.navigation.NavDestination.Templates"),
        )
        assertTrue(
            NavigationHelpers.shouldReturnToClipsOnBack("com.clipvault.app.ui.navigation.NavDestination.Vault"),
        )
        assertTrue(
            NavigationHelpers.shouldReturnToClipsOnBack("com.clipvault.app.ui.navigation.NavDestination.Settings"),
        )
        assertFalse(
            NavigationHelpers.shouldReturnToClipsOnBack("com.clipvault.app.ui.navigation.NavDestination.Scan"),
        )
    }

    @Test
    fun defaultAccentSource_defaultsToClassicBlueEvenOnAndroid12Plus() {
        assertEquals(AccentSource.CLASSIC_BLUE, defaultAccentSource(Build.VERSION_CODES.S))
        assertEquals(AccentSource.CLASSIC_BLUE, defaultAccentSource(Build.VERSION_CODES.O))
    }
}
