package com.pashkite.artium

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.pashkite.artium.ui.ArtiumApp
import com.pashkite.artium.ui.navigation.ArtiumTab
import com.pashkite.artium.ui.navigation.ROUTE_SETTINGS
import com.pashkite.artium.ui.theme.ArtiumTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArtiumShellTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun compactLayout_rendersBottomNavBar_andAllFiveTabsNavigateCleanly() {
        composeRule.setContent {
            ArtiumTheme {
                ArtiumApp(windowWidthSizeClass = WindowWidthSizeClass.Compact)
            }
        }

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
        composeRule.setContent {
            ArtiumTheme {
                ArtiumApp(windowWidthSizeClass = WindowWidthSizeClass.Expanded)
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()
    }

    @Test
    fun homeTopBarSettingsButton_navigatesToSettings_andBackReturnsHome() {
        composeRule.setContent {
            ArtiumTheme {
                ArtiumApp(windowWidthSizeClass = WindowWidthSizeClass.Compact)
            }
        }

        composeRule.onNodeWithTag("home_settings_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("screen_$ROUTE_SETTINGS").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_back_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("screen_${ArtiumTab.HOME.route}").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
    }
}
