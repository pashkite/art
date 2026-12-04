package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MannequinKinematicsAndRenderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val base = Mannequin3DEngine.createDefaultSkeleton()

    private fun pose(vararg rot: Pair<String, Vec3>): List<ArticulatedJoint> {
        val m = rot.toMap()
        return base.map { j -> m[j.id]?.let { j.withClampedRotation(it.x, it.y, it.z) } ?: j }
    }

    private fun pos(s: List<ArticulatedJoint>) = Mannequin3DEngine.solveWorldPositions(s)

    private fun close(a: Vec3, b: Vec3, tol: Float = 1e-4f) =
        abs(a.x - b.x) < tol && abs(a.y - b.y) < tol && abs(a.z - b.z) < tol

    @Test
    fun rotatingTheRoot_movesTheWholeBodyRigidly_evenWithBentJoints() {
        // With angles summed along the chain (the old solver) this fails as soon as joints bend on
        // more than one axis; proper matrix composition keeps every joint at Q * p.
        val bent = arrayOf(
            "spine" to Vec3(20f, 15f, -10f),
            "shoulder_R" to Vec3(-60f, 30f, -40f),
            "elbow_R" to Vec3(-80f, 20f, 0f),
            "hip_L" to Vec3(-40f, 20f, 15f),
            "knee_L" to Vec3(60f, 0f, 0f),
        )
        val before = pos(pose(*bent))
        val q = Vec3(25f, 40f, 10f)
        val after = pos(pose(*bent, "pelvis" to q))
        val rq = Mat3.euler(q.x, q.y, q.z)
        for ((id, p) in before) assertThat(close(after.getValue(id), rq * p)).isTrue()
    }

    @Test
    fun boneLengthsArePreservedInEveryPreset() {
        val rest = pos(base)
        for (preset in Mannequin3DEngine.PRESETS) {
            val posed = pos(Mannequin3DEngine.applyPreset(base, preset))
            for (j in base) {
                val parent = j.parentId ?: continue
                val l0 = (rest.getValue(j.id) - rest.getValue(parent)).length()
                val l1 = (posed.getValue(j.id) - posed.getValue(parent)).length()
                assertThat(abs(l0 - l1)).isLessThan(1e-4f)
            }
        }
    }

    @Test
    fun presetsUseOnlyAnglesInsideJointLimits() {
        val byId = base.associateBy { it.id }
        for (preset in Mannequin3DEngine.PRESETS) {
            for ((id, r) in preset.jointRotations) {
                val joint = byId[id]
                assertThat(joint).isNotNull()
                assertThat(joint!!.limits.contains(r.x, r.y, r.z)).isTrue()
            }
        }
        assertThat(Mannequin3DEngine.PRESETS.map { it.id }.toSet()).hasSize(20)
    }

    @Test
    fun jointsBendTheAnatomicalWay() {
        val rest = pos(base)
        // The figure faces +Z and its left side is +X.
        assertThat(rest.getValue("hip_L").x).isGreaterThan(0f)
        assertThat(rest.getValue("foot_L").z).isGreaterThan(rest.getValue("ankle_L").z)

        // Hip flexion swings the knee forward; knee flexion swings the ankle back behind the knee.
        val step = pos(pose("hip_L" to Vec3(-60f, 0f, 0f), "knee_L" to Vec3(70f, 0f, 0f)))
        assertThat(step.getValue("knee_L").z).isGreaterThan(0.2f)
        assertThat(step.getValue("ankle_L").z).isLessThan(step.getValue("knee_L").z)

        // Elbow flexion brings the hand forward; shoulder abduction lifts the arm outward.
        val bend = pos(pose("elbow_L" to Vec3(-90f, 0f, 0f)))
        assertThat(bend.getValue("wrist_L").z).isGreaterThan(0.2f)
        val raise = pos(pose("shoulder_L" to Vec3(0f, 0f, 90f), "shoulder_R" to Vec3(0f, 0f, -90f)))
        assertThat(raise.getValue("elbow_L").x).isGreaterThan(rest.getValue("shoulder_L").x + 0.2f)
        assertThat(raise.getValue("elbow_R").x).isLessThan(rest.getValue("shoulder_R").x - 0.2f)

        // Spine flexion bends the upper body forward.
        assertThat(pos(pose("spine" to Vec3(40f, 0f, 0f))).getValue("head").z).isGreaterThan(0.3f)

        // Finger flexion curls toward the palm, which faces the thigh (toward the body's midline).
        val fist = pos(pose("index_1_L" to Vec3(80f, 0f, 0f), "index_2_L" to Vec3(90f, 0f, 0f)))
        assertThat(fist.getValue("index_3_L").x).isLessThan(rest.getValue("index_3_L").x - 0.02f)
    }

    @Test
    fun seatedPreset_hasHorizontalThighsAndVerticalShins() {
        val sit = pos(Mannequin3DEngine.applyPreset(base, Mannequin3DEngine.PRESETS.first { it.nameKo == "의자에 앉기" }))
        val thigh = sit.getValue("knee_L") - sit.getValue("hip_L")
        val shin = sit.getValue("ankle_L") - sit.getValue("knee_L")
        assertThat(abs(thigh.y)).isLessThan(0.03f)
        assertThat(thigh.z).isGreaterThan(0.35f)
        assertThat(abs(shin.z)).isLessThan(0.03f)
        assertThat(shin.y).isLessThan(-0.35f)
    }

    @Test
    fun crossedArmsPreset_handsCrossInFrontOfTheChest() {
        val p = pos(Mannequin3DEngine.applyPreset(base, Mannequin3DEngine.PRESETS.first { it.nameKo == "팔짱 끼기" }))
        val chest = p.getValue("chest")
        // Each hand reaches across the midline, in front of the rib cage (its front surface is ~0.12).
        assertThat(p.getValue("wrist_L").x).isLessThan(0.02f)
        assertThat(p.getValue("wrist_R").x).isGreaterThan(-0.02f)
        assertThat(p.getValue("wrist_L").z).isGreaterThan(chest.z + 0.15f)
        assertThat(p.getValue("wrist_R").z).isGreaterThan(chest.z + 0.15f)
    }

    @Test
    fun proportionsChangeLengthsButKeepThePose() {
        val posed = Mannequin3DEngine.applyPreset(base, Mannequin3DEngine.PRESETS[2])
        val longLegs = Mannequin3DEngine.applyProportions(posed, MannequinProportions(legLength = 1.2f))
        assertThat(longLegs.map { Triple(it.rotXDeg, it.rotYDeg, it.rotZDeg) })
            .isEqualTo(posed.map { Triple(it.rotXDeg, it.rotYDeg, it.rotZDeg) })
        val a = pos(posed)
        val b = pos(longLegs)
        val thighA = (a.getValue("knee_L") - a.getValue("hip_L")).length()
        val thighB = (b.getValue("knee_L") - b.getValue("hip_L")).length()
        assertThat(thighB / thighA).isWithin(1e-3f).of(1.2f)
        // Out-of-range factors are clamped.
        assertThat(MannequinProportions(armLength = 5f).clamped().armLength).isEqualTo(MannequinProportions.MAX)
    }

    private fun Bitmap.lum(x: Int, y: Int): Int {
        val c = getPixel(x, y)
        return (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
    }

    @Test
    fun renderer_drawsASolidShadedFigure_withLightAndShadow() {
        val cam = MannequinCamera(yawDeg = 0f, pitchDeg = 8f, showJointAxes = false)
        val img = MannequinRenderer.render(base, cam, 200, 200, supersample = 1)
        val background = MannequinRenderer.render(base, cam.copy(panX = 50f), 200, 200, supersample = 1) // figure off screen

        // The torso centre is covered by the body (not background/floor).
        val proj = MannequinRenderer.Projector(cam, 200, 200)
        val (grounded, _) = MannequinRenderer.groundedTransforms(base)
        val p = FloatArray(3)
        proj.project(grounded.getValue("chest").position, p)
        val cx = p[0].toInt()
        val cy = p[1].toInt()
        assertThat(img.getPixel(cx, cy)).isNotEqualTo(background.getPixel(cx, cy))

        // Shading follows the light: lit from the figure's left (+X) vs right (-X), the chest's two sides swap brightness.
        val fromLeft = MannequinRenderer.render(base, cam.copy(lightAzimuthDeg = 90f, lightElevationDeg = 20f), 200, 200, supersample = 1)
        val fromRight = MannequinRenderer.render(base, cam.copy(lightAzimuthDeg = -90f, lightElevationDeg = 20f), 200, 200, supersample = 1)
        val leftSide = cx + 5 // the figure's left side is on the viewer's right in the front view
        val rightSide = cx - 5
        assertThat(fromLeft.lum(leftSide, cy)).isGreaterThan(fromLeft.lum(rightSide, cy))
        assertThat(fromRight.lum(rightSide, cy)).isGreaterThan(fromRight.lum(leftSide, cy))

        // The floor shadow darkens floor pixels; turning it off removes it. Light from the figure's
        // side so the shadow falls beside it (light from the front would hide it behind the body).
        val top = cam.copy(pitchDeg = 60f, lightAzimuthDeg = 90f, lightElevationDeg = 45f)
        val withShadow = MannequinRenderer.render(base, top, 200, 200, supersample = 1)
        val noShadow = MannequinRenderer.render(base, top.copy(showFloorShadow = false), 200, 200, supersample = 1)
        var darker = 0
        for (y in 0 until 200) for (x in 0 until 200) {
            if (withShadow.lum(x, y) + 10 < noShadow.lum(x, y)) darker++
        }
        assertThat(darker).isGreaterThan(200)
    }

    @Test
    fun tappingAJointOnScreenSelectsIt() {
        val cam = MannequinCamera(yawDeg = 0f, pitchDeg = 8f)
        val (grounded, _) = MannequinRenderer.groundedTransforms(base)
        val p = FloatArray(3)
        MannequinRenderer.Projector(cam, 400, 400).project(grounded.getValue("knee_R").position, p)
        assertThat(MannequinRenderer.pickJoint(base, cam, 400, 400, p[0] + 2f, p[1] - 2f)).isEqualTo("knee_R")
        assertThat(MannequinRenderer.pickJoint(base, cam, 400, 400, 2f, 2f)).isNull()
    }

    @Test
    fun poseStore_savesListsLoadsAndDeletes() {
        val store = MannequinPoseStore(tmp.newFolder("poses"))
        val posed = Mannequin3DEngine.applyPreset(base, Mannequin3DEngine.PRESETS[4])
        store.save("a", "앉기", posed, MannequinProportions(legLength = 1.1f), nowMs = 1L)
        store.save("b", "기본", base, MannequinProportions(), nowMs = 2L)
        val list = store.list()
        assertThat(list.map { it.id }).containsExactly("b", "a").inOrder()
        val a = list.first { it.id == "a" }
        assertThat(a.joints).isEqualTo(posed)
        assertThat(a.proportions.legLength).isEqualTo(1.1f)
        assertThat(store.delete("a")).isTrue()
        assertThat(store.list().map { it.id }).containsExactly("b")
    }
}
