package com.pashkite.artium

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.content.LessonReference
import com.pashkite.artium.core.content.ReferenceImage
import com.pashkite.artium.core.content.ReferenceImageLibrary
import com.pashkite.artium.feature.learning.LessonReferencesCard
import com.pashkite.artium.ui.theme.ArtiumTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LessonReferenceImagesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun ReferenceImage.reference() = LessonReference(
        id = id, lessonIds = lessonIds, whyKo = whyKo, verifiedDate = bundledDate,
        provider = provider, title = title, author = author, date = date,
        license = license, licenseUrl = licenseUrl, sourceUrl = sourceUrl,
        adultNudity = adultNudity,
    )

    @Test
    fun actualReferenceImageChangesWithoutStalePictureAndKeepsOriginalLink() {
        val catalog = ReferenceImageLibrary(ApplicationProvider.getApplicationContext<Context>()).all()
        val first = catalog.first { !it.adultNudity && it.modificationNote.isNotBlank() }
        val second = catalog.first { !it.adultNudity && it.id != first.id && it.title != first.title }
        val firstDesc = "${first.title}, ${first.author}"
        val secondDesc = "${second.title}, ${second.author}"
        val selected = mutableStateOf(first.reference())
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        composeRule.setContent {
            ArtiumTheme {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        LessonReferencesCard(listOf(selected.value))
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 20_000) {
            composeRule.onAllNodesWithContentDescription(firstDesc).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(firstDesc).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("수정: ${first.modificationNote}").assertExists()
        composeRule.onNodeWithText("원본 열기").performScrollTo().performClick()
        assertThat(opened).containsExactly(first.sourceUrl)

        composeRule.runOnIdle { selected.value = second.reference() }
        composeRule.waitUntil(timeoutMillis = 20_000) {
            composeRule.onAllNodesWithContentDescription(secondDesc).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(firstDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(secondDesc).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("원본 열기").performScrollTo().performClick()
        assertThat(opened).containsExactly(first.sourceUrl, second.sourceUrl).inOrder()

        composeRule.runOnIdle {
            selected.value = second.reference().copy(id = "absent-reference-for-test", title = "링크만 있는 참고 자료")
        }
        composeRule.onNodeWithContentDescription(secondDesc).assertDoesNotExist()
        composeRule.onNodeWithText("원본 열기").assertExists()
    }
}
