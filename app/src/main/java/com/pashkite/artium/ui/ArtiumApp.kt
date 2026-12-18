package com.pashkite.artium.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Draw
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
import com.pashkite.artium.feature.learning.HomeDashboardScreen
import com.pashkite.artium.feature.learning.LearningHubScreen
import com.pashkite.artium.feature.library.LibraryScreen
import com.pashkite.artium.feature.practice.PracticeHubScreen
import com.pashkite.artium.feature.review.ReviewScreen
import com.pashkite.artium.feature.settings.SettingsScreen
import com.pashkite.artium.feature.studio.StudioScreen
import com.pashkite.artium.ui.navigation.ArtiumTab
import com.pashkite.artium.ui.navigation.ROUTE_SETTINGS
import com.pashkite.artium.ui.navigation.ROUTE_STUDIO
import com.pashkite.artium.ui.navigation.ROUTE_STUDIO_PATTERN
import com.pashkite.artium.ui.navigation.ARG_LESSON_ID
import com.pashkite.artium.ui.navigation.studioRouteForLesson

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtiumApp(
    windowWidthSizeClass: WindowWidthSizeClass,
    navController: NavHostController = rememberNavController(),
    homeContent: @Composable (onOpenLearning: () -> Unit, onOpenStudio: () -> Unit, onOpenPractice: () -> Unit) -> Unit = { onLearning, onStudio, onPractice ->
        HomeDashboardScreen(
            onOpenLessonTab = onLearning,
            onOpenStudio = onStudio,
            onOpenPractice = onPractice,
        )
    },
    learningContent: @Composable (onOpenInStudio: (String) -> Unit) -> Unit = { open -> LearningHubScreen(onOpenInStudio = open) },
    practiceContent: @Composable () -> Unit = { PracticeHubScreen() },
    libraryContent: @Composable () -> Unit = { LibraryScreen() },
    reviewContent: @Composable () -> Unit = { ReviewScreen() },
    studioContent: @Composable (lessonId: String?, onExit: () -> Unit) -> Unit = { lessonId, onExit ->
        StudioScreen(onExit = onExit, lessonId = lessonId)
    },
    settingsContent: @Composable () -> Unit = { SettingsScreen() },
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    // The studio destination carries an optional "?lessonId=" pattern; compare by the bare route.
    val currentRoute = navBackStackEntry?.destination?.route?.substringBefore('?') ?: ArtiumTab.HOME.route
    val isSubRoute = currentRoute == ROUTE_SETTINGS || currentRoute == ROUTE_STUDIO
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
            if (currentRoute == ROUTE_STUDIO) {
                // The studio draws its own single 48dp bar (back, workspaces, undo/redo, save state, REC,
                // export); a second app bar above it would only take canvas room.
            } else if (isSubRoute) {
                TopAppBar(
                    title = {
                        Text(
                            text = if (currentRoute == ROUTE_SETTINGS) {
                                stringResource(R.string.screen_settings)
                            } else {
                                "Artium 스튜디오"
                            },
                        )
                    },
                    navigationIcon = {
                        // Route the toolbar arrow through the system back dispatcher so the studio's
                        // BackHandler (save-before-exit) runs exactly as it does for gesture/back key.
                        val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                        IconButton(
                            onClick = { backDispatcher?.onBackPressed() ?: navController.popBackStack() },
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
                        IconButton(
                            onClick = { navController.navigate(ROUTE_STUDIO) },
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("open_studio_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Draw,
                                contentDescription = "드로잉 스튜디오 열기",
                            )
                        }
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
            if (!isSubRoute && !useNavRail) {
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
                .padding(innerPadding)
                // Insets already applied here are consumed, so inner windowInsetsPadding (the studio's
                // gesture-edge padding) only adds what is still missing.
                .consumeWindowInsets(innerPadding),
        ) {
            if (!isSubRoute && useNavRail) {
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
                composable(ArtiumTab.HOME.route) {
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_${ArtiumTab.HOME.route}")) {
                        homeContent(
                            { navigateToTab(ArtiumTab.LEARNING) },
                            { navController.navigate(ROUTE_STUDIO) },
                            { navigateToTab(ArtiumTab.PRACTICE) },
                        )
                    }
                }
                composable(ArtiumTab.LEARNING.route) {
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_${ArtiumTab.LEARNING.route}")) {
                        learningContent { lessonId -> navController.navigate(studioRouteForLesson(lessonId)) }
                    }
                }
                composable(ArtiumTab.PRACTICE.route) {
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_${ArtiumTab.PRACTICE.route}")) {
                        practiceContent()
                    }
                }
                composable(ArtiumTab.LIBRARY.route) {
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_${ArtiumTab.LIBRARY.route}")) {
                        libraryContent()
                    }
                }
                composable(ArtiumTab.REVIEW.route) {
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_${ArtiumTab.REVIEW.route}")) {
                        reviewContent()
                    }
                }
                composable(
                    ROUTE_STUDIO_PATTERN,
                    arguments = listOf(
                        androidx.navigation.navArgument(ARG_LESSON_ID) {
                            type = androidx.navigation.NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_$ROUTE_STUDIO")) {
                        // Back pops only the studio, so a lesson opened from 학습 is shown again where it was.
                        studioContent(entry.arguments?.getString(ARG_LESSON_ID)) { navController.popBackStack() }
                    }
                }
                composable(ROUTE_SETTINGS) {
                    Box(modifier = Modifier.fillMaxSize().testTag("screen_$ROUTE_SETTINGS")) {
                        settingsContent()
                    }
                }
            }
        }
    }
}
