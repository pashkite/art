package com.pashkite.artium.feature.studio

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.drawing.brush.DefaultBrushes
import com.pashkite.artium.core.model.BrushTip
import com.pashkite.artium.core.model.GrainTexture
import com.pashkite.artium.core.model.TipShape
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrushSettingsStudioTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var vm: StudioViewModel
    private val brush get() = vm.drawingController.state.value.selectedBrush

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = StudioViewModel(context, PoseFakeProjects(), PoseFakeSettings(), UnconfinedTestDispatcher())
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    @Config(qualifiers = "w800dp-h1280dp-mdpi")
    fun shapeAndSurface_areChangedInThePicker_andKeptInTheOwnBrush() {
        vm.drawingController.selectBrush(DefaultBrushes.byId("brush_soft_paint"))
        rule.setContent {
            val ui by vm.uiState.collectAsState()
            val canvas by vm.drawingController.state.collectAsState()
            BrushPickerWindow(ui, canvas, vm, onClose = {}, modifier = Modifier.fillMaxSize())
        }
        // The list of brushes has room of its own in the window, and the families narrow it down.
        val list = rule.onNodeWithTag("brush_list").fetchSemanticsNode().boundsInRoot
        assertThat(list.height).isGreaterThan(200f)
        rule.onNodeWithText("꾸미기").performClick()
        rule.onNodeWithText("물감 튀기기").assertIsDisplayed()
        rule.onNodeWithText("브러시 세부 설정 (부드러운 채색)").performScrollTo().performClick()
        // The rows scroll sideways inside a panel that scrolls down.
        rule.onNodeWithText("표면 질감").performScrollTo()
        rule.onNodeWithText("스펀지").performScrollTo().performClick()
        rule.onNodeWithText("흩뿌리기와 흔들림").performScrollTo()
        rule.onNodeWithText("수채화지").performScrollTo().performClick()
        rule.onNodeWithText("표면 질감").performScrollTo()
        rule.onNodeWithText("획 방향으로 돌기").performScrollTo().performClick()
        rule.runOnIdle {
            assertThat(brush.tip!!.shape).isEqualTo(TipShape.SPONGE)
            assertThat(brush.tip!!.grain).isEqualTo(GrainTexture.WATERCOLOR)
            assertThat(brush.tip!!.followStroke).isTrue()
            vm.saveSelectedBrushAsCustom("내 스펀지")
            assertThat(vm.uiState.value.customBrushes.last().tip).isEqualTo(brush.tip)
        }
    }

    @Test
    fun ownBrushes_goThroughAFile_andStrangeFilesAreRefused() {
        vm.drawingController.selectBrush(DefaultBrushes.byId("brush_leaves"))
        vm.saveSelectedBrushAsCustom("내 잎")
        val file = File(context.cacheDir, "brushes.json")
        vm.exportCustomBrushes(android.net.Uri.fromFile(file))
        rule.waitUntil(5_000) { file.exists() && file.length() > 0 }
        val before = vm.uiState.value.customBrushes.size
        vm.importCustomBrushes(android.net.Uri.fromFile(file))
        rule.waitUntil(5_000) { vm.uiState.value.customBrushes.size > before }
        assertThat(vm.uiState.value.customBrushes.last().tip).isEqualTo(DefaultBrushes.byId("brush_leaves").tip)
        assertThat(vm.uiState.value.customBrushes.map { it.id }.toSet()).hasSize(vm.uiState.value.customBrushes.size)
        val now = vm.uiState.value.customBrushes.size
        file.writeText("not a brush")
        vm.importCustomBrushes(android.net.Uri.fromFile(file))
        rule.waitUntil(5_000) { vm.uiState.value.statusBannerKo?.contains("브러시 파일이 아니거나") == true }
        assertThat(vm.uiState.value.customBrushes).hasSize(now)
    }

    @Test
    fun aBrushFromAFile_isBroughtWithinLimits() {
        val wild = DefaultBrushes.byId("brush_round").copy(minSizePx = 900f, maxSizePx = -3f, spacingRatio = Float.NaN, tip = BrushTip(count = 100000, scatter = 1e9f, flow = -1f))
        val b = wild.withinLimits()
        assertThat(b.maxSizePx).isAtLeast(b.minSizePx)
        assertThat(b.spacingRatio).isEqualTo(0.1f)
        assertThat(b.tip!!.count).isEqualTo(16)
        assertThat(b.tip!!.scatter).isEqualTo(4f)
        b.toStrokeStyle(0xFF000000L)
    }
}
