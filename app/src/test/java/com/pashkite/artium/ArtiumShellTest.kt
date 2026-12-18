package com.pashkite.artium

import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.pashkite.artium.ui.ArtiumApp
import com.pashkite.artium.ui.navigation.ArtiumTab
import com.pashkite.artium.ui.navigation.ROUTE_SETTINGS
import com.pashkite.artium.ui.navigation.ROUTE_STUDIO
import com.pashkite.artium.ui.theme.ArtiumTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ArtiumShellTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setShell(widthSizeClass: WindowWidthSizeClass) {
        composeRule.setContent {
            ArtiumTheme {
                ArtiumApp(
                    windowWidthSizeClass = widthSizeClass,
                    homeContent = { _, _, _ -> Text("home") },
                    learningContent = { Text("learning") },
                    practiceContent = { Text("practice") },
                    libraryContent = { Text("library") },
                    reviewContent = { Text("review") },
                    studioContent = { _ -> Text("studio") },
                    settingsContent = { Text("settings") },
                )
            }
        }
    }

    @Test
    fun compactLayout_rendersBottomNavBar_andAllFiveTabsNavigateCleanly() {
        setShell(WindowWidthSizeClass.Compact)

        composeRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("screen_${ArtiumTab.HOME.route}").assertIsDisplayed()

        ArtiumTab.entries.forEach { tab ->
            composeRule.onNodeWithTag("tab_${tab.route}").performClick()
            composeRule.onNodeWithTag("screen_${tab.route}").assertIsDisplayed()
        }
    }

    @Test
    fun expandedLayout_rendersNavRail_insteadOfBottomBar() {
        setShell(WindowWidthSizeClass.Expanded)

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()
    }

    @Test
    fun homeTopBarButtons_navigateToSettingsAndStudio_andBackReturnsHome() {
        setShell(WindowWidthSizeClass.Compact)

        composeRule.onNodeWithTag("home_settings_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("screen_$ROUTE_SETTINGS").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_back_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("screen_${ArtiumTab.HOME.route}").assertIsDisplayed()

        composeRule.onNodeWithTag("open_studio_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("screen_$ROUTE_STUDIO").assertIsDisplayed()
        // The studio draws its own single bar: no app bar (and so no second back arrow) above it.
        composeRule.onNodeWithTag("settings_back_button").assertDoesNotExist()
    }
}
