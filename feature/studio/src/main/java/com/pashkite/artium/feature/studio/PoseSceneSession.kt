package com.pashkite.artium.feature.studio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pashkite.artium.feature.practice.BodyShape
import com.pashkite.artium.feature.practice.FaceExpression
import com.pashkite.artium.feature.practice.FigureBase
import com.pashkite.artium.feature.practice.HairStyle
import com.pashkite.artium.feature.practice.PoseScene
import com.pashkite.artium.feature.practice.PoseSceneEngine
import com.pashkite.artium.feature.practice.PropKind
import com.pashkite.artium.feature.practice.SavedMannequinPose
import com.pashkite.artium.feature.practice.SceneAngle
import com.pashkite.artium.feature.practice.SceneCamera
import com.pashkite.artium.feature.practice.SceneFigure
import com.pashkite.artium.feature.practice.SceneModel
import com.pashkite.artium.feature.practice.SceneModelStore
import com.pashkite.artium.feature.practice.ScenePoses
import com.pashkite.artium.feature.practice.SceneProjector
import com.pashkite.artium.feature.practice.SceneProp
import com.pashkite.artium.feature.practice.SceneShot
import com.pashkite.artium.feature.practice.Vec3
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * One editing session of the 3D composition over the canvas (ADR-0029): the scene, what is selected,
 * undo, and what the gestures do. Positions are document pixels, so the scene lines up with the artwork
 * at any zoom. Compose state only; used on the main thread.
 */
@Stable
class PoseSceneSession(
    initial: PoseScene,
    val docWidth: Float,
    val docHeight: Float,
    /** Layer to replace when the scene comes from this artwork. */
    val replacesLayer: String? = null,
) {
    var scene by mutableStateOf(initial)
        private set
    var selectedId by mutableStateOf(initial.figures.firstOrNull()?.id ?: initial.props.firstOrNull()?.id)
        private set
    var jointId by mutableStateOf<String?>(null)
    var asReference by mutableStateOf(true)
    var applying by mutableStateOf(false)
    var savedPoses by mutableStateOf<List<SavedMannequinPose>>(emptyList())

    /** 3D files the user has brought in, newest first. */
    var models by mutableStateOf<List<SceneModelStore.Entry>>(emptyList())
    var importing by mutableStateOf(false)

    /** Why the last file could not be used. */
    var importProblem by mutableStateOf<String?>(null)

    /** Goes up when a model the scene refers to has been read, so that the picture is drawn again. */
    var modelsRead by mutableIntStateOf(0)

    private val undoStack = ArrayDeque<PoseScene>()
    private var undoCount by mutableIntStateOf(0)
    private val start = initial

    val canUndo: Boolean get() = undoCount > 0
    val changed: Boolean get() = scene != start
    val figure: SceneFigure? get() = scene.figure(selectedId)
    val prop: SceneProp? get() = scene.prop(selectedId)

    // ---- edits and undo ----

    private var lastKey: Any? = null
    private var lastAt = 0L

    /** Changes with the same [key] shortly after each other (a slider, a drag) are undone together. */
    fun edit(key: Any, atMs: Long = System.currentTimeMillis(), change: (PoseScene) -> PoseScene) {
        val next = change(scene)
        if (next == scene) return
        if (key != lastKey || atMs - lastAt > MERGE_MS) push(scene)
        lastKey = key
        lastAt = atMs
        scene = next
    }

    private fun push(s: PoseScene) {
        undoStack.addLast(s)
        if (undoStack.size > 60) undoStack.removeFirst()
        undoCount = undoStack.size
    }

    fun undo() {
        scene = undoStack.removeLastOrNull() ?: return
        undoCount = undoStack.size
        lastKey = null
        if (scene.figure(selectedId) == null && scene.prop(selectedId) == null) select(scene.figures.firstOrNull()?.id)
    }

    fun select(id: Int?) {
        if (id == selectedId) return
        selectedId = id
        jointId = null
    }

    fun editFigure(key: Any, change: (SceneFigure) -> SceneFigure) {
        val f = figure ?: return
        edit(key to f.id) { it.withFigure(change(f)) }
    }

    fun editProp(key: Any, change: (SceneProp) -> SceneProp) {
        val p = prop ?: return
        edit(key to p.id) { it.withProp(change(p)) }
    }

    fun editCamera(key: Any, change: (SceneCamera) -> SceneCamera) = edit("camera" to key) { it.copy(camera = change(it.camera)) }

    fun setPose(rotations: Map<String, Vec3>) = editFigure(Any()) { it.copy(rotations = rotations) }

    /** Also shows the faces again if they were hidden, so the change can be seen. */
    fun setFace(key: Any, face: FaceExpression) {
        val id = figure?.id ?: return
        edit(id to key) { s -> s.copy(showFace = true, figures = s.figures.map { if (it.id == id) it.copy(face = face) else it }) }
    }

    fun addFigure() {
        if (scene.figures.size >= PoseScene.MAX_FIGURES) return
        val id = scene.nextId()
        val x = (scene.figures.maxOfOrNull { it.x } ?: -0.8f) + 0.8f
        edit(Any()) { s -> s.copy(figures = s.figures + newFigure(id, s.figures.lastOrNull()).copy(x = x)).framed() }
        select(id)
    }

    /** Someone who is easy to tell from [beside]: the other body and another hair shape. */
    private fun newFigure(id: Int, beside: SceneFigure?): SceneFigure {
        val male = beside?.base == FigureBase.FEMALE
        return SceneFigure(
            id, ScenePoses.RELAXED.rotations,
            body = beside?.body ?: BodyShape(),
            base = if (male) FigureBase.MALE else FigureBase.FEMALE,
            hair = if (male) HairStyle.SHORT else if (beside == null) HairStyle.BOB else HairStyle.LONG,
        )
    }

    fun addProp(kind: PropKind) {
        if (scene.props.size >= PoseScene.MAX_PROPS) return
        val id = scene.nextId()
        val near = figure ?: scene.figures.firstOrNull()
        edit(Any()) { s -> s.copy(props = s.props + SceneProp(id, kind, x = (near?.x ?: 0f) + 0.7f, z = near?.z ?: 0f)) }
        select(id)
    }

    /** Puts an imported model beside the selected figure, as large as its file says. */
    fun addModel(id: String, model: SceneModel) {
        if (scene.props.size >= PoseScene.MAX_PROPS) return
        val near = figure ?: scene.figures.firstOrNull()
        val prop = SceneProp(
            scene.nextId(), PropKind.MODEL, x = (near?.x ?: 0f) + 0.45f + model.width / 2, z = near?.z ?: 0f,
            width = model.width, height = model.height, depth = model.depth, model = id,
        )
        edit(Any()) { s -> s.copy(props = s.props + prop).framed() }
        select(prop.id)
    }

    fun removeSelected() {
        val id = selectedId ?: return
        edit(Any()) { s -> s.copy(figures = s.figures.filter { it.id != id }, props = s.props.filter { it.id != id }) }
        select(scene.figures.firstOrNull()?.id ?: scene.props.firstOrNull()?.id)
    }

    /** Two people in a common arrangement; the poses they already have are kept. */
    fun arrange(pair: PairLayout) {
        val a = scene.figures.firstOrNull() ?: newFigure(1, null)
        val b = scene.figures.getOrNull(1) ?: newFigure(maxOf(scene.nextId(), a.id + 1), a)
        edit(Any()) { s ->
            s.copy(
                figures = listOf(
                    a.copy(x = -pair.gap / 2, z = 0f, yawDeg = pair.leftYaw),
                    b.copy(x = pair.gap / 2, z = pair.behind, yawDeg = pair.rightYaw),
                ) + s.figures.drop(2),
            ).framed()
        }
        select(a.id)
    }

    fun setAngle(a: SceneAngle) = editCamera(Any()) { it.copy(yawDeg = a.yawDeg, pitchDeg = a.pitchDeg, rollDeg = a.rollDeg) }

    fun setShot(shot: SceneShot) {
        val f = figure ?: scene.figures.firstOrNull() ?: return
        val h = PoseSceneEngine.standingHeight(f)
        // Follow the pose: a sitting figure's head is lower than a standing one's.
        val joint = PoseSceneEngine.jointPositions(f).getValue("head")
        val head = joint.y + 0.08f * f.body.head * f.scale
        val close = shot == SceneShot.FACE
        val top = head / (h * SceneShot.FACE.centre)
        editCamera(Any()) { it.copy(targetX = if (close) joint.x else f.x, targetZ = if (close) joint.z else f.z, targetY = h * shot.centre * top, frame = h * shot.frame) }
    }

    fun showAll() = edit(Any()) { it.framed() }

    // ---- touch ----

    fun projector() = SceneProjector(scene.camera, docWidth, docHeight)

    sealed interface Grab {
        data class Joint(val figureId: Int, val joint: String, val depth: Float, val dx: Float, val dy: Float) : Grab
        data class Ground(val id: Int, val dx: Float, val dz: Float) : Grab
        data object Camera : Grab
    }

    /** Handles of the selected figure on screen: joint id and document position. */
    fun jointHandles(): List<Pair<String, Vec3>> {
        val f = figure ?: return emptyList()
        val p = projector()
        val joints = PoseSceneEngine.jointPositions(f)
        return PoseSceneEngine.HANDLES.map { it to p.project(if (it == "head") joints.getValue(it) + PoseSceneEngine.crown(f) else joints.getValue(it)) }.filter { it.second.z > SceneProjector.NEAR }
    }

    /** The ring on the floor in front of the selected object that slides it around. */
    fun groundHandle(): Vec3? {
        val (x, z) = figure?.let { it.x to it.z } ?: prop?.let { it.x to it.z } ?: return null
        val yaw = Math.toRadians(scene.camera.yawDeg.toDouble())
        val off = 0.42f
        return projector().project(Vec3(x + (sin(yaw) * off).toFloat(), 0f, z + (cos(yaw) * off).toFloat())).takeIf { it.z > SceneProjector.NEAR }
    }

    /** What a touch at document point ([x], [y]) takes hold of; [reach] is a finger's width in document pixels. */
    fun grab(x: Float, y: Float, reach: Float): Grab {
        val ground = groundHandle()
        var best: Grab = Grab.Camera
        var bestDistance = reach
        for ((joint, at) in jointHandles()) {
            val d = hypot(at.x - x, at.y - y)
            if (d < bestDistance) {
                bestDistance = d
                best = Grab.Joint(checkNotNull(selectedId), joint, at.z, at.x - x, at.y - y)
            }
        }
        if (ground != null && hypot(ground.x - x, ground.y - y) < bestDistance) {
            val hit = projector().onPlane(x, y, 0f)
            val (ox, oz) = figure?.let { it.x to it.z } ?: prop!!.let { it.x to it.z }
            if (hit != null) best = Grab.Ground(checkNotNull(selectedId), ox - hit.x, oz - hit.z)
        }
        return best
    }

    /** One-finger drag to ([x], [y]), having moved ([dx], [dy]) since the last event; [key] is this gesture. */
    fun drag(grab: Grab, x: Float, y: Float, dx: Float, dy: Float, key: Any) {
        when (grab) {
            is Grab.Joint -> {
                val f = scene.figure(grab.figureId) ?: return
                val handle = projector().unproject(x + grab.dx, y + grab.dy, grab.depth)
                val target = if (grab.joint == "head") handle + PoseSceneEngine.crown(f).let { Vec3(-it.x, -it.y, -it.z) } else handle
                edit(key) { it.withFigure(PoseSceneEngine.drag(f, grab.joint, target)) }
            }
            is Grab.Ground -> {
                val hit = projector().onPlane(x, y, 0f) ?: return
                val nx = (hit.x + grab.dx).coerceIn(-LIMIT, LIMIT)
                val nz = (hit.z + grab.dz).coerceIn(-LIMIT, LIMIT)
                edit(key) { s ->
                    s.figure(grab.id)?.let { s.withFigure(it.copy(x = nx, z = nz)) } ?: s.prop(grab.id)?.let { s.withProp(it.copy(x = nx, z = nz)) } ?: s
                }
            }
            Grab.Camera -> {
                val turn = 200f / minOf(docWidth, docHeight)
                edit(key) { s ->
                    val c = s.camera
                    s.copy(camera = c.copy(yawDeg = wrap(c.yawDeg - dx * turn), pitchDeg = (c.pitchDeg + dy * turn).coerceIn(-89f, 89f)))
                }
            }
        }
    }

    /** Two fingers: the picture follows them, and pinching brings the camera closer. */
    fun panZoom(dx: Float, dy: Float, zoom: Float, key: Any) = edit(key) { s ->
        val c = s.camera
        val perPixel = c.frame / minOf(docWidth, docHeight)
        val yaw = Math.toRadians(c.yawDeg.toDouble())
        val pitch = Math.toRadians(c.pitchDeg.toDouble())
        val roll = Math.toRadians(c.rollDeg.toDouble())
        // The camera's right and up directions in the scene.
        val a = (-dx * cos(roll) + dy * sin(roll)).toFloat() * perPixel
        val b = (dx * sin(roll) + dy * cos(roll)).toFloat() * perPixel
        s.copy(
            camera = c.copy(
                targetX = (c.targetX + a * cos(yaw) - b * sin(pitch) * sin(yaw)).toFloat().coerceIn(-LIMIT, LIMIT),
                targetY = (c.targetY + b * cos(pitch)).toFloat().coerceIn(-1f, 5f),
                targetZ = (c.targetZ - a * sin(yaw) - b * sin(pitch) * cos(yaw)).toFloat().coerceIn(-LIMIT, LIMIT),
                frame = (c.frame / zoom).coerceIn(0.2f, 12f),
            ),
        )
    }

    companion object {
        private const val MERGE_MS = 900L
        private const val LIMIT = 6f

        private fun wrap(deg: Float): Float = ((deg + 180f) % 360f + 360f) % 360f - 180f
    }
}

enum class PairLayout(val labelKo: String, val gap: Float, val leftYaw: Float, val rightYaw: Float, val behind: Float = 0f) {
    FACING("마주 보기", 0.9f, 90f, -90f),
    SIDE_BY_SIDE("나란히", 0.75f, 0f, 0f),
    BACK_TO_BACK("등 맞대기", 0.42f, -90f, 90f),
    DEPTH("앞뒤로", 0.9f, 0f, 0f, -1.6f),
}
