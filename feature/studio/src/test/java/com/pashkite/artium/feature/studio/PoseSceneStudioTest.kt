package com.pashkite.artium.feature.studio

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.LayerType
import com.pashkite.artium.core.model.Project
import com.pashkite.artium.core.model.UserSettings
import com.pashkite.artium.core.model.repository.ProjectRepository
import com.pashkite.artium.core.model.repository.SettingsRepository
import com.pashkite.artium.feature.practice.PoseSceneEngine
import com.pashkite.artium.feature.practice.PoseScene
import com.pashkite.artium.feature.practice.PropKind
import com.pashkite.artium.feature.practice.SceneShot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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

/** ADR-0029: the 3D composition in the studio, from opening it to editing it again. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PoseSceneStudioTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: StudioViewModel
    private lateinit var view: android.view.View
    private val canvasView = CanvasViewState()
    private lateinit var before: com.pashkite.artium.core.drawing.input.ViewportTransform

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = StudioViewModel(ApplicationProvider.getApplicationContext<Context>(), PoseFakeProjects(), PoseFakeSettings(), UnconfinedTestDispatcher())
        vm.selectWorkspaceTab(StudioWorkspaceTab.CANVAS)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun session() = checkNotNull(vm.uiState.value.poseScene)
    private fun layers() = vm.drawingController.state.value.layers

    /** Pictures of the screens for a person to look at; only when a folder is given. */
    private fun shot(name: String) {
        val dir = System.getenv("ARTIUM_SHOTS") ?: return
        rule.waitForIdle()
        Thread.sleep(500)
        rule.runOnIdle {
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(b))
            java.io.File(dir).mkdirs()
            java.io.File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun touch_movesWhatIsUnderTheFinger() {
        val s = PoseSceneSession(PoseScene().framed(), 1000f, 1400f)
        s.addFigure()
        val moved = checkNotNull(s.figure)
        // A joint follows the finger.
        val (joint, at) = s.jointHandles().first { it.first == "wrist_R" }
        val grab = s.grab(at.x + 6f, at.y - 4f, 40f)
        assertThat((grab as PoseSceneSession.Grab.Joint).joint).isEqualTo(joint)
        s.drag(grab, at.x + 66f, at.y - 184f, 60f, -180f, "g1")
        val now = s.jointHandles().first { it.first == joint }.second
        assertThat(now.x).isWithin(8f).of(at.x + 60f)
        assertThat(now.y).isWithin(8f).of(at.y - 180f)
        // The head is held above the crown and still follows.
        val top = s.jointHandles().first { it.first == "head" }.second
        s.drag(s.grab(top.x, top.y, 40f), top.x + 40f, top.y + 10f, 40f, 10f, "g1b")
        assertThat(s.jointHandles().first { it.first == "head" }.second.x).isGreaterThan(top.x + 15f)
        s.undo()
        // So does the ring on the floor.
        val ring = checkNotNull(s.groundHandle())
        s.drag(s.grab(ring.x, ring.y, 40f), ring.x - 120f, ring.y + 50f, -120f, 50f, "g2")
        assertThat(checkNotNull(s.groundHandle()).x).isWithin(2f).of(ring.x - 120f)
        assertThat(checkNotNull(s.groundHandle()).y).isWithin(2f).of(ring.y + 50f)
        // Anywhere else turns the camera; two fingers carry the picture along.
        assertThat(s.grab(2f, 2f, 40f)).isEqualTo(PoseSceneSession.Grab.Camera)
        s.editCamera("roll") { it.copy(rollDeg = 25f, pitchDeg = 30f) }
        val target = s.scene.camera.let { com.pashkite.artium.feature.practice.Vec3(it.targetX, it.targetY, it.targetZ) }
        s.panZoom(70f, -40f, 1f, "g3")
        val p = s.projector().project(target)
        assertThat(p.x).isWithin(1f).of(570f)
        assertThat(p.y).isWithin(1f).of(660f)
        repeat(4) { s.undo() }
        assertThat(s.figure).isEqualTo(moved)
        s.undo()
        assertThat(s.scene.figures).hasSize(1)
        assertThat(s.canUndo).isFalse()
        assertThat(s.changed).isFalse()
    }

    @Test fun sliders_undoTogether_andObjectsStayWithinTheirNumber() {
        val s = PoseSceneSession(PoseScene().framed(), 1000f, 1000f)
        for (i in 1..20) s.edit("light", atMs = i * 30L) { it.copy(lightAzimuthDeg = i.toFloat()) }
        s.undo()
        assertThat(s.scene.lightAzimuthDeg).isEqualTo(45f)
        repeat(12) { s.addFigure(); s.addProp(PropKind.BOX) }
        assertThat(s.scene.figures).hasSize(PoseScene.MAX_FIGURES)
        assertThat(s.scene.props).hasSize(PoseScene.MAX_PROPS)
        repeat(20) { s.removeSelected() }
        assertThat(s.scene.figures.size + s.scene.props.size).isEqualTo(0)
        s.setShot(SceneShot.FACE); s.showAll(); PairLayout.entries.forEach(s::arrange)
        assertThat(s.scene.figures).hasSize(2)
    }

    @Test fun applying_addsAReferenceLayer_andEditingAgainReplacesIt() {
        val before = layers()
        vm.openPoseScene()
        assertThat(session().replacesLayer).isNull()
        session().setShot(SceneShot.WAIST)
        vm.applyPoseScene()
        assertThat(vm.uiState.value.poseScene).isNull()
        val placed = layers()
        assertThat(placed).hasSize(before.size + 2)
        val scene = placed[before.size]
        assertThat(scene.type == LayerType.REFERENCE || scene.props.isReferenceLayer).isTrue()
        assertThat(scene.isExcludedFromTimelapse()).isTrue()
        assertThat(scene.props.opacity).isEqualTo(0.5f)
        assertThat(scene.rasterBitmap!!.getPixel(540, 700) ushr 24).isEqualTo(255)
        val drawing = vm.drawingController.state.value.activeLayerId
        assertThat(drawing).isEqualTo(placed.last().id)

        vm.openPoseScene()
        val again = session()
        assertThat(again.replacesLayer).isEqualTo(scene.id)
        assertThat(again.changed).isFalse()
        again.addFigure()
        vm.applyPoseScene()
        assertThat(layers()).hasSize(placed.size)
        assertThat(layers()[before.size].id).isNotEqualTo(scene.id)
        assertThat(layers()[before.size].props.opacity).isEqualTo(0.5f)
        assertThat(vm.drawingController.state.value.activeLayerId).isEqualTo(drawing)

        // Deleted since: it is added as a new layer, and as a normal one if asked.
        vm.deleteLayer(layers()[before.size].id)
        vm.openPoseScene()
        assertThat(session().replacesLayer).isNull()
        assertThat(session().scene.figures).hasSize(2)
        session().asReference = false
        vm.applyPoseScene()
        assertThat(layers().count { it.props.name == "3D 구도" && !it.isExcludedFromTimelapse() }).isEqualTo(1)
    }

    @Test fun savedPose_isSharedWithThePracticeScreen() {
        vm.openPoseScene()
        val s = session()
        s.editFigure("x") { PoseSceneEngine.setRotation(it, "elbow_L", com.pashkite.artium.feature.practice.Vec3(-70f, 0f, 0f)) }
        val pose = s.figure!!.rotations
        vm.savePose("구도 시험")
        assertThat(s.savedPoses.map { it.name }).contains("구도 시험")
        s.setPose(emptyMap())
        vm.loadPose(s.savedPoses.first { it.name == "구도 시험" })
        assertThat(s.figure!!.rotations).isEqualTo(pose)
    }

    private fun openFromScreen(open: () -> Unit) {
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            StudioScreen(canvasView = canvasView, viewModel = vm, lessonGuideViewModel = LessonGuideViewModel(com.pashkite.artium.core.content.CurriculumLoader(ApplicationProvider.getApplicationContext()), PoseFakeSettings()))
        }
        rule.waitForIdle()
        before = canvasView.viewport
        open()
        rule.onNodeWithTag("pose_scene_overlay").assertIsDisplayed()
        rule.waitForIdle()
    }

    private fun dragOnCanvas(from: Offset, by: Offset) = rule.onNodeWithTag("pose_scene_canvas").performTouchInput {
        down(from); for (i in 1..8) moveTo(from + by * (i / 8f)); up()
    }

    private fun useTheScreen(name: String) {
        shot("$name-1-open")
        val s = session()
        val yaw = s.scene.camera.yawDeg
        dragOnCanvas(Offset(60f, 330f), Offset(90f, 0f))
        // The whole canvas is in the part of the screen the panel leaves free.
        for (joint in listOf("head", "ankle_L")) {
            val at = rule.runOnIdle { s.jointHandles().first { it.first == joint }.second }
            val on = rule.runOnIdle { canvasView.viewport.documentToScreen(at.x, at.y) }
            val area = rule.onNodeWithTag("pose_scene_canvas").fetchSemanticsNode().positionInRoot
            val panel = rule.onNodeWithTag("pose_scene_panel").fetchSemanticsNode().boundsInRoot
            assertThat(panel.contains(area + Offset(on.x, on.y))).isFalse()
        }
        rule.runOnIdle { assertThat(s.scene.camera.yawDeg).isLessThan(yaw - 5f) }
        // The hand goes where the finger goes.
        fun handle(id: String) = rule.runOnIdle {
            s.jointHandles().first { it.first == id }.second.let { canvasView.viewport.documentToScreen(it.x, it.y) }.let { Offset(it.x, it.y) }
        }
        val hand = handle("wrist_L")
        dragOnCanvas(hand, Offset(-20f, -90f))
        assertThat((handle("wrist_L") - (hand + Offset(-20f, -90f))).getDistance()).isLessThan(12f)
        shot("$name-1b-hand")
        rule.onNodeWithText("표정").performScrollTo().performClick()
        rule.onNodeWithText("얼굴 크게 보기").performScrollTo().performClick()
        rule.onNodeWithText("윙크").performScrollTo().performClick()
        shot("$name-1c-face")
        rule.runOnIdle { assertThat(s.figure!!.face).isEqualTo(com.pashkite.artium.feature.practice.ExpressionPreset.WINK.face) }
        rule.onNodeWithText("되돌리기").performClick()
        rule.runOnIdle { assertThat(s.figure!!.face).isEqualTo(com.pashkite.artium.feature.practice.FaceExpression()) }
        rule.onNodeWithText("되돌리기").performClick()
        rule.onNodeWithText("옷").performScrollTo().performClick()
        rule.onNodeWithText("세일러 교복").performScrollTo().performClick()
        // The rows scroll sideways inside a panel that scrolls down.
        rule.onNodeWithText("다리").performScrollTo()
        rule.onNode(androidx.compose.ui.test.hasContentDescription("아래옷 갈색")).performScrollTo().performClick()
        shot("$name-1d-clothes")
        rule.runOnIdle {
            assertThat(s.figure!!.outfit).isEqualTo(com.pashkite.artium.feature.practice.OutfitPreset.SAILOR.outfit.copy(bottomColor = com.pashkite.artium.feature.practice.ClothColor.BROWN))
        }
        rule.onNodeWithText("인물·소품").performScrollTo().performClick()
        rule.onNodeWithText("+ 인물").performScrollTo().performClick()
        rule.onNodeWithText("마주 보기").performScrollTo().performClick()
        shot("$name-2-two")
        rule.onNodeWithText("구도").performScrollTo().performClick()
        rule.onNodeWithText("앙각").performScrollTo().performClick()
        shot("$name-3-low")
        rule.onNodeWithText("되돌리기").performClick()
        rule.onNodeWithText("몸·머리").performScrollTo().performClick()
        rule.onNodeWithText("SD 3등신").performScrollTo().performClick()
        shot("$name-4-body")
        rule.onNodeWithTag("pose_scene_apply").performClick()
        rule.waitUntil(10_000) { vm.uiState.value.poseScene == null }
        rule.runOnIdle { assertThat(layers().any { it.props.name == "3D 구도" }).isTrue() }
        shot("$name-5-applied")
        rule.runOnIdle { assertThat(canvasView.viewport).isEqualTo(before) }
        // A stroke goes to the new layer, not to the 3D scene that was open.
        rule.runOnIdle { assertThat(vm.drawingController.state.value.layers.last().props.name).contains("래스터") }
    }

    @Test fun aModelFromAFile_goesIntoTheScene_andTravelsInsideTheArtwork() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val file = java.io.File(app.cacheDir, "chair.obj").apply { writeText("v 0 0 0\nv 1 0 0\nv 0 2 0\nv 0 0 1\nf 1 2 3\nf 1 3 4\nf 1 4 2\nf 2 4 3\n") }
        vm.openPoseScene()
        vm.importModel(android.net.Uri.fromFile(file))
        rule.waitUntil(5_000) { session().props().isNotEmpty() }
        val id = checkNotNull(session().props().single().model)
        assertThat(session().models.map { it.name }).contains("chair")
        assertThat(session().prop!!.height).isWithin(0.01f).of(1f)

        file.writeText("hello")
        vm.importModel(android.net.Uri.fromFile(file))
        rule.waitUntil(5_000) { session().importProblem != null }
        assertThat(session().props()).hasSize(1)

        vm.applyPoseScene()
        rule.waitUntil(10_000) { vm.uiState.value.poseScene == null }
        vm.saveCurrentProject()
        rule.waitUntil(10_000) { "models3d/$id" in vm.drawingController.documentExtras.keys }
    }

    private fun PoseSceneSession.props() = scene.props

    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun tablet_composesOverTheCanvas() {
        openFromScreen { rule.onNode(androidx.compose.ui.test.hasContentDescription("3D로 구도 잡기")).performScrollTo().performClick() }
        useTheScreen("tablet")
    }

    @Test @Config(qualifiers = "w411dp-h860dp-xhdpi") fun phone_composesOverTheCanvas() {
        openFromScreen {
            rule.runOnIdle { vm.toggleEditPanel() }
            rule.onNodeWithText("3D로 구도 잡기").performScrollTo().performClick()
        }
        useTheScreen("phone")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun leavingWithChanges_asksFirst() {
        openFromScreen { rule.runOnIdle { vm.openPoseScene() } }
        rule.onNodeWithText("닫기").performClick()
        rule.runOnIdle { assertThat(vm.uiState.value.poseScene).isNull() }
        rule.runOnIdle { vm.openPoseScene(); session().addProp(PropKind.BALL) }
        rule.onNodeWithText("닫기").performClick()
        rule.onNodeWithText("계속 편집").performClick()
        rule.runOnIdle { assertThat(vm.uiState.value.poseScene).isNotNull() }
        rule.onNodeWithText("닫기").performClick()
        rule.onNodeWithText("그만두기").performClick()
        rule.runOnIdle { assertThat(vm.uiState.value.poseScene).isNull() }
    }
}

internal class PoseFakeSettings : SettingsRepository {
    private val flow = MutableStateFlow(UserSettings())
    override val settings: Flow<UserSettings> = flow
    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        flow.value = transform(flow.value)
    }
    override suspend fun resetToDefaults() {
        flow.value = UserSettings()
    }
}

internal class PoseFakeProjects : ProjectRepository {
    private val projects = MutableStateFlow<List<Project>>(emptyList())
    override fun observeActiveProjects(): Flow<List<Project>> = projects.map { list -> list.filter { !it.isTrashed } }
    override fun observeTrashedProjects(): Flow<List<Project>> = projects.map { list -> list.filter { it.isTrashed } }
    override suspend fun getById(projectId: String): Project? = projects.value.firstOrNull { it.id == projectId }
    override suspend fun upsert(project: Project) { projects.value = projects.value.filterNot { it.id == project.id } + project }
    override suspend fun softDelete(projectId: String, deletedAtMs: Long) {}
    override suspend fun restoreFromTrash(projectId: String) {}
    override suspend fun permanentlyDelete(projectId: String) { projects.value = projects.value.filterNot { it.id == projectId } }
    override suspend fun purgeExpiredTrash(nowMs: Long, retentionDays: Int): Int = 0
    override suspend fun clearCache(): Long = 0L
}
