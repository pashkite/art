package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.feature.practice.FaceDrawing.Ink
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FaceExpressionTest {
    private val mesh = checkNotNull(SkinnedMesh.load("female"))

    private fun picture(f: SceneFigure, yaw: Float = 0f, style: SceneStyle = SceneStyle.SOLID): IntArray {
        val h = PoseSceneEngine.jointPositions(f).getValue("head")
        val scene = PoseScene(listOf(f), camera = SceneCamera(yaw, 0f, 0f, h.x, h.y + 0.05f, h.z, 0.4f), showGrid = false, showFaceGuide = false, style = style)
        return PoseSceneRenderer.render(scene, 200, 200).pixels
    }

    private fun changed(a: IntArray, b: IntArray) = a.indices.count { a[it] != b[it] }

    private fun ys(e: FaceExpression, ink: Ink, left: Boolean) =
        FaceDrawing.shapes(mesh, e).filter { it.ink == ink && (it.points[0] < 0f) == left }.flatMap { s -> s.points.filterIndexed { i, _ -> i % 3 == 1 } }

    @Test
    fun everyPreset_looksDifferentFromEveryOther_inEveryStyle_evenUnderAFringe() {
        for (style in SceneStyle.entries) for (hair in listOf(HairStyle.NONE, HairStyle.BOB)) {
            val pictures = ExpressionPreset.entries.map { it to picture(SceneFigure(1, hair = hair, face = it.face), style = style) }
            for (i in pictures.indices) for (j in 0 until i) {
                assertWithMessage("$style $hair ${pictures[i].first} ${pictures[j].first}").that(changed(pictures[i].second, pictures[j].second)).isGreaterThan(40)
            }
        }
    }

    @Test
    fun everythingLiesJustAboveTheSkin_onEveryBody_atTheEndsOfEverySlider() {
        val faces = ExpressionPreset.entries.map { it.face } + listOf(
            FaceExpression(1.3f, 1.3f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 1.6f, true), FaceExpression(0.05f, 0.05f, 1f, -1f, -1f, -1f, -1f, -1f, 1f, 0.5f, true),
        )
        for (name in FigureBase.entries.map { it.mesh } + "plain") {
            val m = checkNotNull(SkinnedMesh.load(name))
            val headY = m.restPositions[m.boneNames.indexOf("head")].y
            fun corner(t: Int, k: Int) = ((m.triangles[t * 3 + k].toInt() and 0xFFFF) * 3).let { Vec3(m.positions[it], m.positions[it + 1], m.positions[it + 2]) }
            val skin = (0 until m.triangleCount).map { t -> Array(3) { corner(t, it) } }.filter { c -> c.all { it.y > headY - 0.09f && it.z > 0f } }
            for (e in faces) for (s in FaceDrawing.shapes(m, e)) {
                for (v in s.points) assertThat(v.isFinite()).isTrue()
                // Every third point is enough; the triangle test is exact.
                for (i in 0 until s.points.size / 3 step 3) {
                    val p = Vec3(s.points[i * 3], s.points[i * 3 + 1], s.points[i * 3 + 2])
                    assertWithMessage("$name $e ${s.ink} $p").that(skin.minOf { (a, b, c) -> distance(p, a, b, c) }).isLessThan(0.0035f)
                }
            }
        }
    }

    /** From [p] to the nearest point of a triangle. */
    private fun distance(p: Vec3, a: Vec3, b: Vec3, c: Vec3): Float {
        val n = (b - a).cross(c - a).norm()
        val q = p - n * (p - a).dot(n)
        fun inside(u: Vec3, v: Vec3) = (v - u).cross(q - u).dot(n) >= 0f
        if (inside(a, b) && inside(b, c) && inside(c, a)) return (p - q).len()
        fun edge(u: Vec3, v: Vec3) = (v - u).let { d -> (p - (u + d * ((p - u).dot(d) / d.dot(d)).coerceIn(0f, 1f))).len() }
        return minOf(edge(a, b), edge(b, c), edge(c, a))
    }

    @Test
    fun aShutEyeHasNoIris_andTheOtherEyeKeepsIts() {
        val wink = FaceExpression(eyeR = 0f)
        assertThat(ys(wink, Ink.IRIS, left = false)).isEmpty()
        assertThat(ys(wink, Ink.IRIS, left = true)).isNotEmpty()
        // The iris never leaves the opening.
        val half = FaceExpression(eyeL = 0.4f, gazeY = 1f)
        assertThat(ys(half, Ink.IRIS, true).max()).isAtMost(ys(half, Ink.WHITE, true).max() + 1e-4f)
    }

    @Test
    fun mirroringAFigure_mirrorsItsFace() {
        val f = SceneFigure(1, face = FaceExpression(eyeL = 0f, gazeX = 0.5f, browAngle = 0.4f))
        assertThat(PoseSceneEngine.mirrored(f).face).isEqualTo(FaceExpression(eyeR = 0f, gazeX = -0.5f, browAngle = 0.4f))
        assertThat(PoseSceneEngine.mirrored(PoseSceneEngine.mirrored(f)).face).isEqualTo(f.face)
    }

    @Test
    fun theFaceIsNotSeenFromBehind() {
        for (hair in HairStyle.entries) {
            val a = picture(SceneFigure(1, hair = hair), yaw = 180f)
            val b = picture(SceneFigure(1, hair = hair, face = ExpressionPreset.SHOUT.face), yaw = 180f)
            assertWithMessage(hair.name).that(changed(a, b)).isEqualTo(0)
        }
    }

    @Test
    fun scenesSavedBeforeExpressions_openWithACalmFace_andExpressionsAreSaved() {
        assertThat(PoseScene.decode("""{"figures":[{"id":3}]}""").figures.single().face).isEqualTo(FaceExpression())
        val scene = PoseScene(listOf(SceneFigure(1, face = ExpressionPreset.SHY.face)))
        assertThat(PoseScene.decode(scene.encode())).isEqualTo(scene)
    }
}
