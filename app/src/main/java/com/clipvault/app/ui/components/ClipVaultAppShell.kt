package com.clipvault.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.clipvault.app.ui.navigation.BottomNavItem
import com.clipvault.app.ui.navigation.ClipVaultNavHost
import com.clipvault.app.ui.navigation.NavDestination
import com.clipvault.app.ui.navigation.NavigationHelpers
import com.clipvault.app.ui.navigation.isTopLevelRoute
import com.clipvault.app.ui.theme.AccentSource
import com.clipvault.app.ui.theme.ThemeMode
import com.clipvault.app.ui.theme.ThemeSettings

/**
 * Top-level application shell with adaptive navigation (Bottom Bar vs Navigation Rail).
 */
@Composable
fun ClipVaultAppShell(
    windowWidthSizeClass: WindowWidthSizeClass,
    themeSettings: ThemeSettings,
    onModeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentSource) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onHighContrastChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestination: NavDestination = NavDestination.Clips,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val isTopLevel = isTopLevelRoute(currentRoute)

    val isWideScreen = windowWidthSizeClass == WindowWidthSizeClass.Expanded ||
        windowWidthSizeClass == WindowWidthSizeClass.Medium

    fun navigateToTab(destination: NavDestination) {
        navController.navigate(destination) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    if (NavigationHelpers.shouldReturnToClipsOnBack(currentRoute)) {
        BackHandler {
            navigateToTab(NavDestination.Clips)
        }
    }

    if (isWideScreen) {
        // Tablet / Foldable / Landscape: Navigation Rail on the left
        Row(modifier = modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = isTopLevel,
                enter = slideInHorizontally { -it } + fadeIn(),
                exit = slideOutHorizontally { -it } + fadeOut(),
            ) {
                NavigationRail(
                    header = {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            modifier = Modifier.padding(vertical = 16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                ) {
                    BottomNavItem.entries.forEach { item ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.hasRoute(item.destination::class)
                        } == true

                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(item.destination) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = stringResource(item.labelRes),
                                )
                            },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
            }

            Scaffold(modifier = Modifier.weight(1f)) { innerPadding ->
                ClipVaultNavHost(
                    navController = navController,
                    themeSettings = themeSettings,
                    onModeChange = onModeChange,
                    onAccentChange = onAccentChange,
                    onAmoledChange = onAmoledChange,
                    onHighContrastChange = onHighContrastChange,
                    modifier = Modifier.padding(innerPadding),
                    startDestination = startDestination,
                )
            }
        }
    } else {
        // Compact Phone: Bottom Navigation Bar
        Scaffold(
            modifier = modifier.fillMaxSize(),
            bottomBar = {
                AnimatedVisibility(
                    visible = isTopLevel,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    NavigationBar {
                        BottomNavItem.entries.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.hasRoute(item.destination::class)
                            } == true

                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(item.destination) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes),
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            ClipVaultNavHost(
                navController = navController,
                themeSettings = themeSettings,
                onModeChange = onModeChange,
                onAccentChange = onAccentChange,
                onAmoledChange = onAmoledChange,
                onHighContrastChange = onHighContrastChange,
                modifier = Modifier.padding(innerPadding),
                startDestination = startDestination,
            )
        }
    }
}

