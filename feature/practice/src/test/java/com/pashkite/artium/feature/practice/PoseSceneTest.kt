package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** ADR-0029: posing, camera and rendering of the 3D composition. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PoseSceneTest {
    private val stand = SceneFigure(1)
    private fun at(f: SceneFigure, joint: String) = PoseSceneEngine.jointPositions(f).getValue(joint)
    private fun near(a: Vec3, b: Vec3) = (a - b).len()
    private fun lowest(f: SceneFigure) = PoseSceneEngine.pose(f).vertices.filterIndexed { i, _ -> i % 3 == 1 }.min()

    private fun assertWithinLimits(f: SceneFigure) {
        for ((id, r) in f.rotations) {
            val l = PoseSceneEngine.joint(id)!!.limits
            assertWithMessage(id).that(r.x).isIn(com.google.common.collect.Range.closed(l.minXDeg - 0.01f, l.maxXDeg + 0.01f))
            assertWithMessage(id).that(r.y).isIn(com.google.common.collect.Range.closed(l.minYDeg - 0.01f, l.maxYDeg + 0.01f))
            assertWithMessage(id).that(r.z).isIn(com.google.common.collect.Range.closed(l.minZDeg - 0.01f, l.maxZDeg + 0.01f))
        }
    }

    @Test
    fun draggedHandsAndFeet_reachTheTargetWithinJointLimits_forEveryBodyAndPlace() {
        val offsets = listOf(Vec3(0.2f, 0.5f, 0.25f), Vec3(0f, 0.3f, 0.35f), Vec3(0.1f, 0.2f, 0.2f))
        for (body in BodyPreset.entries) {
            val f = SceneFigure(1, body = body.shape, x = 1.2f, z = -0.7f, yawDeg = 130f, scale = 0.8f)
            val reach = body.shape.arms * 0.8f
            for (o in offsets) {
                val target = at(f, "wrist_R") + Mat3.rotY(130f) * (o * reach)
                val moved = PoseSceneEngine.drag(f, "wrist_R", target)
                assertWithMessage("${body.labelKo} $o").that(near(at(moved, "wrist_R"), target)).isLessThan(0.03f)
                assertWithinLimits(moved)
                // The other arm and the legs stay as they were.
                assertThat(near(at(moved, "ankle_L"), at(f, "ankle_L"))).isLessThan(1e-3f)
            }
            val foot = at(f, "ankle_L") + Mat3.rotY(130f) * (Vec3(-0.05f, 0.3f, 0.3f) * (body.shape.legs * 0.8f))
            val kick = PoseSceneEngine.drag(f, "ankle_L", foot)
            assertWithMessage(body.labelKo).that(near(at(kick, "ankle_L"), foot)).isLessThan(0.04f)
            assertWithinLimits(kick)
        }
    }

    @Test
    fun aHandDraggedOutOfReach_leansTheBack_andNeverBreaksALimit() {
        val far = at(stand, "wrist_L") + Vec3(-0.2f, 0.4f, 1.4f)
        val f = PoseSceneEngine.drag(stand, "wrist_L", far)
        assertWithinLimits(f)
        assertThat(f.rotations.getValue("spine").len()).isGreaterThan(5f)
        assertThat(near(at(f, "wrist_L"), far)).isLessThan(near(at(stand, "wrist_L"), far) * 0.6f)
    }

    @Test
    fun draggingTheHipsDown_bendsTheKnees_andKeepsBothFeetOnTheFloor() {
        val hips = at(stand, "pelvis")
        val f = PoseSceneEngine.drag(stand, "pelvis", hips + Vec3(0.05f, -0.3f, 0f))
        assertThat(f.rotations.getValue("knee_L").x).isGreaterThan(30f)
        assertThat(f.rotations.getValue("knee_R").x).isGreaterThan(30f)
        for (s in listOf("L", "R")) assertThat(near(at(f, "ankle_$s"), at(stand, "ankle_$s"))).isLessThan(0.04f)
        assertThat(at(f, "pelvis").y).isWithin(0.05f).of(hips.y - 0.3f)
        assertThat(lowest(f)).isWithin(1e-3f).of(0f)
    }

    @Test
    fun everyPoseAndBody_standsOnTheFloor_andLiftRaisesIt() {
        for (p in Mannequin3DEngine.PRESETS) for (b in listOf(BodyPreset.STANDARD, BodyPreset.CHIBI)) {
            assertThat(lowest(stand.copy(rotations = p.jointRotations, body = b.shape))).isWithin(1e-3f).of(0f)
        }
        assertThat(lowest(stand.copy(lift = 0.5f))).isWithin(1e-3f).of(0.5f)
    }

    @Test
    fun bodyPresets_haveTheProportionsTheyAreNamedAfter() {
        val named = mapOf(BodyPreset.STANDARD to 7.8f, BodyPreset.TALL to 8.3f, BodyPreset.TEEN to 6f, BodyPreset.CHIBI to 3f)
        for ((p, heads) in named) assertWithMessage(p.labelKo).that(PoseSceneEngine.headsTall(p.shape)).isWithin(0.25f).of(heads)
    }

    @Test
    fun restBody_matchesTheMannequinOfThePracticeScreen() {
        val pose = Mannequin3DEngine.PRESETS.first { it.id == "pose_04" }
        val old = Mannequin3DEngine.solveWorldPositions(Mannequin3DEngine.applyPreset(Mannequin3DEngine.createDefaultSkeleton(), pose))
        val new = PoseSceneEngine.jointPositions(stand.copy(base = FigureBase.MALE, rotations = pose.jointRotations))
        val shift = new.getValue("pelvis") - old.getValue("pelvis")
        for ((id, p) in old) assertWithMessage(id).that(near(new.getValue(id) - shift, p)).isLessThan(1e-3f)
        // The figure faces the viewer, so its right hand is on the viewer's left.
        assertThat(PoseSceneEngine.joint("wrist_L")!!.nameKo).isEqualTo("오른손목")
        assertThat(at(stand, "wrist_L").x).isLessThan(0f)
    }

    @Test
    fun youngOrStylisedProportions_alwaysUseThePlainBody() {
        for (p in listOf(BodyPreset.TEEN, BodyPreset.CHILD, BodyPreset.CHIBI)) assertThat(PoseSceneEngine.meshOf(FigureBase.FEMALE, p.shape)).isEqualTo("plain")
        assertThat(PoseSceneEngine.meshOf(FigureBase.FEMALE, BodyShape(legs = 0.7f, torso = 0.8f))).isEqualTo("plain")
        assertThat(PoseSceneEngine.meshOf(FigureBase.FEMALE, BodyShape())).isEqualTo("female")
    }

    @Test
    fun everyBodyAndHair_isAClosedWellFormedMesh() {
        val names = FigureBase.entries.map { it.mesh } + "plain" + HairStyle.entries.mapNotNull { it.mesh }
        for (name in names) {
            val m = checkNotNull(SkinnedMesh.load(name)) { name }
            val edges = HashMap<Long, Int>()
            for (t in 0 until m.triangleCount) for (k in 0 until 3) {
                val a = m.triangles[t * 3 + k].toLong() and 0xFFFF
                val b = m.triangles[t * 3 + (k + 1) % 3].toLong() and 0xFFFF
                edges.merge(minOf(a, b) * 65536 + maxOf(a, b), 1, Int::plus)
            }
            assertWithMessage(name).that(edges.values.count { it != 2 }).isLessThan(edges.size / 200)
            for (v in 0 until m.vertexCount) assertThat((0 until 4).sumOf { m.boneWeights[v * 4 + it].toInt() and 0xFF }).isEqualTo(255)
            for (x in m.normals) assertThat(x.isFinite()).isTrue()
        }
        assertThat(checkNotNull(SkinnedMesh.load("female")).lines.count { it.kind == 0 }).isEqualTo(2)
    }

    @Test
    fun handsOfThePosesReachWhatTheyTouch_withinTheJointLimits() {
        for (p in ScenePoses.entries) assertWithinLimits(stand.copy(rotations = p.rotations))
        fun gap(p: ScenePoses, a: String, b: String) = stand.copy(rotations = p.rotations).let { near(at(it, a), at(it, b)) }
        assertThat(gap(ScenePoses.CROSS_LEGS, "wrist_R", "knee_R")).isLessThan(0.16f)
        assertThat(gap(ScenePoses.SWORD, "wrist_L", "wrist_R")).isLessThan(0.12f)
        assertThat(gap(ScenePoses.ARMS_CROSSED, "wrist_L", "elbow_R")).isLessThan(0.16f)
        assertThat(gap(ScenePoses.THINK, "wrist_R", "head")).isLessThan(0.26f)
    }

    @Test
    fun faceAndHair_followTheHead_andHairHidesTheFaceFromBehind() {
        fun picture(yaw: Float, face: Boolean, hair: HairStyle): IntArray {
            val f = stand.copy(rotations = mapOf("head" to Vec3(20f, 30f, 0f)), hair = hair)
            val h = at(f, "head")
            return PoseSceneRenderer.render(PoseScene(listOf(f), camera = SceneCamera(yaw, 0f, 0f, h.x, h.y + 0.06f, h.z, 0.45f), showGrid = false, showFace = face), 200, 200).pixels
        }
        fun changed(a: IntArray, b: IntArray) = a.indices.count { a[it] != b[it] }
        assertThat(changed(picture(30f, true, HairStyle.NONE), picture(30f, false, HairStyle.NONE))).isGreaterThan(200)
        assertThat(changed(picture(210f, true, HairStyle.BOB), picture(210f, false, HairStyle.BOB))).isLessThan(5)
        assertThat(changed(picture(210f, true, HairStyle.LONG), picture(210f, true, HairStyle.NONE))).isGreaterThan(2000)
    }

    @Test
    fun mirroringSwapsSides_andTwiceIsTheSamePose() {
        val f = PoseSceneEngine.drag(stand, "wrist_R", at(stand, "wrist_R") + Vec3(0.2f, 0.6f, 0.2f))
        val m = PoseSceneEngine.mirrored(f)
        val a = at(f, "wrist_R")
        assertThat(near(at(m, "wrist_L"), Vec3(-a.x, a.y, a.z))).isLessThan(1e-3f)
        assertThat(PoseSceneEngine.mirrored(m).rotations.getValue("elbow_R")).isEqualTo(f.rotations.getValue("elbow_R"))
    }

    @Test
    fun rotationsConvertToEulerAnglesAndBack() {
        for (r in listOf(Vec3(20f, -35f, 60f), Vec3(-80f, 10f, -5f), Vec3(0f, 0f, 0f))) {
            val back = PoseSceneEngine.toEuler(Mat3.euler(r.x, r.y, r.z))
            assertThat(near(back, r)).isLessThan(0.01f)
        }
    }

    @Test
    fun projection_goesBothWays_andPerspectiveKeepsTheTargetSize() {
        for (c in listOf(SceneCamera(), SceneCamera(140f, -30f, 20f, 0.4f, 1.2f, -0.3f, 1.4f, 95f), SceneCamera(-60f, 80f, fovDeg = 6f))) {
            val p = SceneProjector(c, 1080f, 1920f)
            for (q in listOf(Vec3(0.3f, 1.1f, 0.2f), Vec3(-0.2f, 0f, 0.4f))) {
                val s = p.project(q)
                assertThat(near(p.unproject(s.x, s.y, s.z), q)).isLessThan(2e-3f)
            }
            val s = p.project(Vec3(0.5f, 0f, 0.4f))
            p.onPlane(s.x, s.y, 0f)?.let { assertThat(near(it, Vec3(0.5f, 0f, 0.4f))).isLessThan(0.01f) }
        }
        fun height(fov: Float): Float {
            val p = SceneProjector(SceneCamera(0f, 0f, fovDeg = fov), 1000f, 1000f)
            return p.project(Vec3(0f, 0f, 0f)).y - p.project(Vec3(0f, 1.9f, 0f)).y
        }
        assertThat(height(10f)).isWithin(1f).of(height(90f))
    }

    @Test
    fun rendering_isTransparentAroundTheFigure_andKnowsWhatIsWhere() {
        val scene = PoseScene(
            figures = listOf(stand, SceneFigure(5, z = -1.5f, x = 0.9f)),
            props = listOf(SceneProp(8, PropKind.BOX, x = -0.9f)),
            camera = SceneCamera(yawDeg = 0f, pitchDeg = 0f, frame = 3.2f),
            showGrid = false, showShadow = false,
        )
        val r = PoseSceneRenderer.render(scene, 400, 400)
        assertThat(r.pixels[0]).isEqualTo(0)
        fun seen(p: Vec3): Int? = SceneProjector(scene.camera, 1f, 1f).project(p).let { r.objectAt(it.x, it.y) }
        assertThat(seen(at(stand, "chest"))).isEqualTo(1)
        assertThat(seen(at(scene.figures[1], "chest"))).isEqualTo(5)
        assertThat(seen(Vec3(-0.9f, 0.25f, 0f))).isEqualTo(8)
        assertThat(r.objectAt(0.99f, 0.01f)).isNull()
        assertThat(r.objectAt(1.5f, 0.5f)).isNull()

        // Someone in front hides who is behind.
        val behind = scene.copy(figures = listOf(SceneFigure(5, z = -1.5f), stand), props = emptyList())
        val b = PoseSceneRenderer.render(behind, 400, 400)
        assertThat(SceneProjector(behind.camera, 1f, 1f).project(at(stand, "chest")).let { b.objectAt(it.x, it.y) }).isEqualTo(1)
    }

    @Test
    fun lineStyle_drawsOnlyLines_andSmoothRenderingKeepsTheCanvasSize() {
        val scene = PoseScene(showGrid = false, style = SceneStyle.LINE, props = listOf(SceneProp(3, PropKind.CYLINDER, x = 0.9f), SceneProp(4, PropKind.BALL, x = -0.9f)))
        val line = PoseSceneRenderer.render(scene, 300, 300).pixels.count { it != 0 }
        val solid = PoseSceneRenderer.render(scene.copy(style = SceneStyle.SOLID, showShadow = false), 300, 300).pixels.count { it != 0 }
        assertThat(line).isGreaterThan(500)
        assertThat(line).isLessThan(solid / 3)
        val b = PoseSceneRenderer.renderSmooth(scene, 210, 330)
        assertThat(b.width to b.height).isEqualTo(210 to 330)
        val big = PoseSceneRenderer.renderSmooth(scene, 4096, 2048)
        assertThat(big.width).isEqualTo(2400)
    }

    @Test
    fun extremeCameras_neverFail() {
        for (fov in listOf(6f, 110f)) for (pitch in listOf(-89f, 0f, 89f)) for (frame in listOf(0.2f, 12f)) {
            val r = PoseSceneRenderer.render(PoseScene(props = listOf(SceneProp(2, PropKind.BOX)), camera = SceneCamera(200f, pitch, 30f, frame = frame, fovDeg = fov)), 120, 90)
            assertThat(r.pixels.size).isEqualTo(120 * 90)
        }
        PoseSceneRenderer.render(PoseScene(figures = emptyList()), 50, 50)
    }

    @Test
    fun scene_survivesSaving() {
        val f = PoseSceneEngine.drag(stand.copy(body = BodyPreset.CHIBI.shape), "head", Vec3(0.1f, 1f, 0.3f)).copy(rotations = HandPose.PEACE.rotations("L"))
        val scene = PoseScene(listOf(f), listOf(SceneProp(2, PropKind.BALL, y = 1f)), SceneCamera(fovDeg = 70f), style = SceneStyle.CEL)
        assertThat(StoredPoseScene.decode(StoredPoseScene(scene, "layer").encode())).isEqualTo(StoredPoseScene(scene, "layer"))
        assertThat(PoseSceneEngine.rotationsOf(PoseSceneEngine.skeletonOf(f)).getValue("ring_1_L").x).isEqualTo(85f)
        assertThat(scene.nextId()).isEqualTo(3)
    }
}
