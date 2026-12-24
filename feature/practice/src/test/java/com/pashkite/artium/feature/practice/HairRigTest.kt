package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HairRigTest {
    private val long = listOf(HairStyle.LONG, HairStyle.PONYTAIL, HairStyle.TWIN)

    private fun hair(f: SceneFigure): List<Vec3> {
        val v = PoseSceneEngine.hair(f, checkNotNull(SkinnedMesh.load(checkNotNull(f.hair.mesh)))).vertices
        return List(v.size / 3) { Vec3(v[it * 3], v[it * 3 + 1], v[it * 3 + 2]) }
    }

    private fun stiff(f: SceneFigure): List<Vec3> {
        val m = checkNotNull(SkinnedMesh.load(checkNotNull(f.hair.mesh)))
        val v = PoseSceneEngine.onHead(f, m, m.positions)
        return List(v.size / 3) { Vec3(v[it * 3], v[it * 3 + 1], v[it * 3 + 2]) }
    }

    @Test
    fun withTheHeadUpright_theHairKeepsItsShape() {
        for (h in long) {
            val f = SceneFigure(1, hair = h)
            val a = hair(f); val b = stiff(f)
            // Above the neck nothing moves at all; further down it only gives way to the shoulders.
            val top = b.maxOf { it.y }
            for (i in a.indices) {
                assertWithMessage("$h $i").that((a[i] - b[i]).len()).isLessThan(if (b[i].y > top - 0.15f) 0.02f else 0.11f)
            }
        }
    }

    @Test
    fun withTheHeadBowedOrTilted_theEndsHangBelowTheirRoots() {
        for (h in long) for (tilt in listOf(Vec3(50f, 0f, 0f), Vec3(-45f, 0f, 0f), Vec3(0f, 0f, 40f))) {
            val f = SceneFigure(1, mapOf("head" to tilt), hair = h)
            val head = PoseSceneEngine.jointPositions(f).getValue("head")
            // The end of the hair is lower than when it was fixed to a bowed head, and never stands up above it.
            val rest = stiff(SceneFigure(1, hair = h))
            val ends = rest.indices.sortedBy { rest[it].y }.take(60)
            val now = hair(f)
            for (i in ends) assertWithMessage("$h $tilt").that(now[i].y).isLessThan(head.y - 0.08f)
        }
    }

    @Test
    fun hairStaysOutOfTheBody_andIsWellFormed_inEveryPose() {
        val body = checkNotNull(SkinnedMesh.load("female"))
        for (h in long) for (p in ScenePoses.entries) {
            val f = SceneFigure(1, p.rotations, hair = h)
            val hung = hair(f)
            assertThat(hung.all { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() }).isTrue()
            val skin = PoseSceneEngine.pose(f)
            // The lowest points are the tips: they must lie outside the trunk and arms.
            val tips = hung.sortedBy { it.y }.take(25)
            val inside = tips.count { t ->
                val i = (0 until body.vertexCount).filter { body.parts[it].toInt() in 2..3 }.minBy { (Vec3(skin.vertices[it * 3], skin.vertices[it * 3 + 1], skin.vertices[it * 3 + 2]) - t).len() }
                (t - Vec3(skin.vertices[i * 3], skin.vertices[i * 3 + 1], skin.vertices[i * 3 + 2])).dot(Vec3(skin.normals[i * 3], skin.normals[i * 3 + 1], skin.normals[i * 3 + 2])) < -0.02f
            }
            assertWithMessage("$h $p").that(inside).isAtMost(5)
        }
    }

    @Test
    fun shortHair_goesWithTheHead() {
        val f = SceneFigure(1, mapOf("head" to Vec3(40f, 20f, 0f)), hair = HairStyle.SHORT)
        assertThat(hair(f)).isEqualTo(stiff(f))
    }
}
