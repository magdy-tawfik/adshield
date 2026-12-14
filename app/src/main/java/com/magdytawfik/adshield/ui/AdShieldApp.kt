package com.magdytawfik.adshield.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.ui.screens.AboutScreen
import com.magdytawfik.adshield.ui.screens.HomeScreen
import com.magdytawfik.adshield.ui.screens.ListsScreen
import com.magdytawfik.adshield.ui.screens.OnboardingScreen
import com.magdytawfik.adshield.ui.screens.SettingsScreen
import com.magdytawfik.adshield.ui.screens.StatsScreen
import com.magdytawfik.adshield.ui.screens.WhitelistScreen
import com.magdytawfik.adshield.ui.screens.WireGuardScreen
import com.magdytawfik.adshield.ui.theme.adShieldColors

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val LISTS = "lists"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val WHITELIST = "whitelist"
    const val ABOUT = "about"
    const val WIREGUARD = "wireguard"
}

private data class Tab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector? = null,
    val iconRes: Int? = null,
    val tag: String
)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.tab_home, Icons.Filled.Home, tag = "nav_home"),
    Tab(Routes.LISTS, R.string.tab_lists, Icons.Filled.List, tag = "nav_lists"),
    Tab(Routes.STATS, R.string.tab_stats, iconRes = R.drawable.ic_stats, tag = "nav_stats"),
    Tab(Routes.SETTINGS, R.string.tab_settings, Icons.Filled.Settings, tag = "nav_settings")
)

@Composable
fun AdShieldApp(
    startOnboarding: Boolean,
    onOnboardingDone: () -> Unit,
    navController: NavHostController = rememberNavController()
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // The bar stays on every screen except onboarding. It used to disappear on the whitelist and
    // about screens, which left home reachable only by pressing back.
    val showTabs = currentRoute != null && currentRoute != Routes.ONBOARDING
    val colors = adShieldColors

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showTabs) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    // Pop everything above the start destination, then go to the
                                    // tab. saveState/restoreState are deliberately NOT used: with
                                    // a flat four-tab graph they save and restore each other's
                                    // back stacks, so tapping الرئيسية could restore a stack that
                                    // still had القوائم on top of it and appear to do nothing.
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            inclusive = false
                                        }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = {
                                if (tab.icon != null) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(tab.iconRes!!),
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            },
                            label = { Text(stringResource(tab.labelRes), style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = colors.muted,
                                unselectedTextColor = colors.muted,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ),
                            modifier = Modifier.testTag(tab.tag)
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = if (startOnboarding) Routes.ONBOARDING else Routes.HOME,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(onFinished = onOnboardingDone)
            }
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenLists = { navController.navigate(Routes.LISTS) },
                    onOpenStats = { navController.navigate(Routes.STATS) },
                    onOpenWireGuard = { navController.navigate(Routes.WIREGUARD) }
                )
            }
            composable(Routes.LISTS) {
                ListsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.STATS) {
                StatsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenWhitelist = { navController.navigate(Routes.WHITELIST) },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) }
                )
            }
            composable(Routes.WHITELIST) {
                WhitelistScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.ABOUT) {
                AboutScreen()
            }
            composable(Routes.WIREGUARD) {
                WireGuardScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
