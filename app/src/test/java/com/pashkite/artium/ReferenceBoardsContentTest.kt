package com.pashkite.artium

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.content.ReferenceImageLibrary
import com.pashkite.artium.core.model.ReferenceBoard
import com.pashkite.artium.core.model.ReferenceBoardItem
import com.pashkite.artium.core.model.ReferenceBoardItemType
import com.pashkite.artium.feature.library.ReferenceBoardsContent
import com.pashkite.artium.ui.theme.ArtiumTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReferenceBoardsContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun largeBoardScrollsByCardAndActionsRetainTheirBoardAndItem() {
        val first = ReferenceBoard(
            id = "a", name = "큰 보드",
            // Duplicate legacy IDs must not crash LazyColumn even when visible.
            items = List(2000) { index ->
                ReferenceBoardItem("item-${index / 2}", ReferenceBoardItemType.NOTE, text = "관찰 $index")
            },
            createdAtMs = 0, updatedAtMs = 0,
        )
        val second = ReferenceBoard(
            id = "b", name = "두 번째 보드",
            items = listOf(ReferenceBoardItem("item-0", ReferenceBoardItemType.NOTE, text = "다른 보드")),
            createdAtMs = 0, updatedAtMs = 0,
        )
        val images = ReferenceImageLibrary(ApplicationProvider.getApplicationContext<Context>())
        val toggled = mutableListOf<Pair<String, String>>()
        val removed = mutableListOf<Pair<String, String>>()
        composeRule.setContent {
            ArtiumTheme {
                ReferenceBoardsContent(
                    boards = listOf(first, second), images = images, onAddNote = {},
                    onToggleGrayscale = { board, id -> toggled += board.id to id },
                    onRemove = { board, id -> removed += board.id to id },
                )
            }
        }
        composeRule.onNodeWithTag("reference_board_list").assertIsDisplayed()
        composeRule.onNodeWithText("관찰 1500").assertDoesNotExist()
        // note + header + card index: an eager one-item-per-board list cannot scroll to 1502.
        composeRule.onNodeWithTag("reference_board_list").performScrollToIndex(1502)
        composeRule.onNodeWithText("관찰 1500").assertIsDisplayed()
        val card = hasAnyAncestor(hasTestTag("board:1:a:card:1500"))
        composeRule.onNode(hasText("흑백 전환") and card).performClick()
        assertThat(toggled).containsExactly("a" to "item-750")
        composeRule.onNodeWithTag("reference_board_list").performScrollToIndex(2003)
        composeRule.onNodeWithText("다른 보드").assertIsDisplayed()
        composeRule.onNode(hasText("보드에서 빼기") and hasAnyAncestor(hasTestTag("board:1:b:card:0"))).performClick()
        assertThat(removed).containsExactly("b" to "item-0")
    }
}
