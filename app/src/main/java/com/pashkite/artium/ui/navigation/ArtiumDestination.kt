package com.pashkite.artium.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.School
import androidx.compose.ui.graphics.vector.ImageVector
import com.pashkite.artium.R

enum class ArtiumTab(
    val route: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME(
        route = "home",
        labelRes = R.string.tab_home,
        descriptionRes = R.string.desc_home,
        icon = Icons.Outlined.Home,
        selectedIcon = Icons.Filled.Home,
    ),
    LEARNING(
        route = "learning",
        labelRes = R.string.tab_learning,
        descriptionRes = R.string.desc_learning,
        icon = Icons.Outlined.School,
        selectedIcon = Icons.Filled.School,
    ),
    PRACTICE(
        route = "practice",
        labelRes = R.string.tab_practice,
        descriptionRes = R.string.desc_practice,
        icon = Icons.Outlined.Brush,
        selectedIcon = Icons.Filled.Brush,
    ),
    LIBRARY(
        route = "library",
        labelRes = R.string.tab_library,
        descriptionRes = R.string.desc_library,
        icon = Icons.Outlined.CollectionsBookmark,
        selectedIcon = Icons.Filled.CollectionsBookmark,
    ),
    REVIEW(
        route = "review",
        labelRes = R.string.tab_review,
        descriptionRes = R.string.desc_review,
        icon = Icons.Outlined.Insights,
        selectedIcon = Icons.Filled.Insights,
    ),
}

const val ROUTE_SETTINGS = "settings"
const val ROUTE_STUDIO = "studio"
