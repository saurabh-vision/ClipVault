package com.clipvault.app.ui.navigation

/**
 * Pure navigation helpers for bottom-tab route mapping and Clips-first back-stack rules.
 */
object NavigationHelpers {

    fun resolveBottomNavItemForRoute(route: String?): BottomNavItem? {
        if (route == null) return null
        return BottomNavItem.entries.firstOrNull { item ->
            val name = item.destination::class.simpleName ?: return@firstOrNull false
            route.endsWith(".$name") || route.endsWith("/$name") || route == name
        }
    }

    /**
     * Returns true when pressing system Back on a top-level non-Clips tab should
     * return to Clips first before exiting the app.
     */
    fun shouldReturnToClipsOnBack(route: String?): Boolean {
        val activeTab = resolveBottomNavItemForRoute(route) ?: return false
        return activeTab != BottomNavItem.CLIPS
    }
}
