package com.pashkite.artium.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pashkite.artium.R
import com.pashkite.artium.ui.navigation.ArtiumTab
import com.pashkite.artium.ui.navigation.ROUTE_SETTINGS

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtiumApp(
    windowWidthSizeClass: WindowWidthSizeClass,
    navController: NavHostController = rememberNavController(),
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ArtiumTab.HOME.route
    val isSettingsRoute = currentRoute == ROUTE_SETTINGS
    val useNavRail = windowWidthSizeClass != WindowWidthSizeClass.Compact

    val currentTab = ArtiumTab.entries.firstOrNull { it.route == currentRoute }

    val navigateToTab: (ArtiumTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        topBar = {
            if (isSettingsRoute) {
                TopAppBar(
                    title = { Text(text = stringResource(R.string.screen_settings)) },
                    navigationIcon = {
                        IconButton(
                            onClick = { navController.popBackStack() },
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("settings_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.cd_navigate_back),
                            )
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        val titleRes = currentTab?.labelRes ?: R.string.app_name
                        Text(text = stringResource(titleRes))
                    },
                    actions = {
                        if (currentRoute == ArtiumTab.HOME.route) {
                            IconButton(
                                onClick = { navController.navigate(ROUTE_SETTINGS) },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("home_settings_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = stringResource(R.string.cd_open_settings),
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (!isSettingsRoute && !useNavRail) {
                NavigationBar(modifier = Modifier.testTag("bottom_nav_bar")) {
                    ArtiumTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.icon,
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = { Text(text = stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag("tab_${tab.route}"),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!isSettingsRoute && useNavRail) {
                NavigationRail(modifier = Modifier.testTag("nav_rail")) {
                    ArtiumTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(tab) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.icon,
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = { Text(text = stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag("tab_${tab.route}"),
                        )
                    }
                }
            }

            NavHost(
                navController = navController,
                startDestination = ArtiumTab.HOME.route,
                modifier = Modifier.weight(1f),
            ) {
                ArtiumTab.entries.forEach { tab ->
                    composable(tab.route) {
                        PlaceholderModuleScreen(
                            title = stringResource(tab.labelRes),
                            description = stringResource(tab.descriptionRes),
                            screenTag = tab.route,
                            subtitle = if (tab == ArtiumTab.HOME) {
                                stringResource(R.string.app_subtitle)
                            } else {
                                null
                            },
                        )
                    }
                }

                composable(ROUTE_SETTINGS) {
                    PlaceholderModuleScreen(
                        title = stringResource(R.string.screen_settings),
                        description = stringResource(R.string.desc_settings),
                        screenTag = ROUTE_SETTINGS,
                    )
                }
            }
        }
    }
}
