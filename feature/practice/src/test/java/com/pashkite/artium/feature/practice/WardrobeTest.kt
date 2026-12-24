package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WardrobeTest {
    private val bodies = listOf("female", "male", "plain").associateWith { checkNotNull(SkinnedMesh.load(it)) }

    /** Every kind of garment at least once, and combinations no preset has. */
    private val outfits = OutfitPreset.entries.map { it.outfit } +
        TopWear.entries.map { Outfit(top = it, bottom = BottomWear.LONG_SKIRT, outer = OuterWear.COAT, legs = LegWear.BARE) } +
        BottomWear.entries.map { Outfit(top = TopWear.HOODIE, bottom = it, outer = OuterWear.BLAZER, legs = LegWear.KNEE_SOCKS, shoes = ShoeWear.BOOTS) } +
        ShoeWear.entries.map { Outfit(bottom = BottomWear.WIDE, shoes = it, legs = LegWear.ANKLE_SOCKS) }

    private fun SkinnedMesh.y(i: Int) = positions[i * 3 + 1]

    @Test
    fun everyGarment_isAWellFormedMesh_onEveryBody() {
        for ((name, body) in bodies) for (o in outfits) for (g in Wardrobe.dress(name, body, o).garments) {
            val m = g.mesh
            val what = "$name ${g.dye} $o"
            assertWithMessage(what).that(m.vertexCount).isLessThan(65536)
            assertWithMessage(what).that(m.triangleCount).isGreaterThan(0)
            assertWithMessage(what).that(m.triangles.all { (it.toInt() and 0xFFFF) < m.vertexCount }).isTrue()
            assertWithMessage(what).that(m.positions.all { it.isFinite() } && m.normals.all { it.isFinite() }).isTrue()
            for (v in 0 until m.vertexCount) assertWithMessage(what).that((0 until 4).sumOf { m.boneWeights[v * 4 + it].toInt() and 0xFF }).isEqualTo(255)
            // Nothing stands far off the body, and nothing goes through the floor.
            val floor = (0 until body.vertexCount).minOf { body.y(it) }
            assertWithMessage(what).that((0 until m.vertexCount).minOf { m.y(it) }).isAtLeast(floor - 0.001f)
            assertWithMessage(what).that(m.positions.maxOf { kotlin.math.abs(it) }).isLessThan(1.1f)
        }
    }

    @Test
    fun hemsAreStraight_andWhereTheyBelong() {
        for ((name, body) in bodies) {
            fun lowest(o: Outfit, dye: Wardrobe.Dye) = Wardrobe.dress(name, body, o).garments.first { it.dye == dye }.mesh.let { m -> (0 until m.vertexCount).minOf { m.y(it) } }
            assertThat(lowest(Outfit(top = TopWear.TSHIRT), Wardrobe.Dye.TOP)).isWithin(0.005f).of(-0.035f)
            assertThat(lowest(Outfit(bottom = BottomWear.SHORTS), Wardrobe.Dye.BOTTOM)).isWithin(0.005f).of(-0.35f)
            assertThat(lowest(Outfit(bottom = BottomWear.TROUSERS), Wardrobe.Dye.BOTTOM)).isWithin(0.005f).of(-0.905f)
            assertThat(lowest(Outfit(bottom = BottomWear.PLEATED), Wardrobe.Dye.BOTTOM)).isWithin(0.005f).of(-0.42f)
        }
    }

    @Test
    fun whatIsUnderCloth_isNotDrawn_butTheHandsAndHeadAre() {
        val body = bodies.getValue("female")
        val d = Wardrobe.dress("female", body, OutfitPreset.HOODIE.outfit)
        assertThat(d.skin.size).isLessThan(body.triangles.size * 2 / 3)
        fun shown(part: Int, tri: ShortArray) = tri.count { body.parts[it.toInt() and 0xFFFF].toInt() == part }
        for (part in listOf(1, 5)) assertThat(shown(part, d.skin)).isGreaterThan(shown(part, body.triangles) * 7 / 10)
        // The shirt under a jacket is left out where the jacket covers it.
        fun shirt(outer: OuterWear) = Wardrobe.dress("female", body, Outfit(top = TopWear.SHIRT, outer = outer)).garments.first { it.dye == Wardrobe.Dye.TOP }.mesh.triangleCount
        assertThat(shirt(OuterWear.BLAZER)).isLessThan(shirt(OuterWear.NONE) / 2)
    }

    @Test
    fun theUnderlayerStaysOnTheHipsAndThighs_whateverIsWorn() {
        for ((name, body) in bodies) for (o in outfits) {
            val d = Wardrobe.dress(name, body, o)
            for (i in 0 until body.vertexCount) if (body.parts[i].toInt() in listOf(2, 4) && body.y(i) in -0.33f..0.29f) {
                assertWithMessage("$name $o ${body.y(i)}").that(d.bare[i]).isAtMost(0f)
            }
        }
    }

    @Test
    fun clothesFollowThePose_andASkirtLiesOnTheLap() {
        val sit = SceneFigure(1, ScenePoses.SIT.rotations, outfit = OutfitPreset.SAILOR.outfit)
        val body = bodies.getValue("female")
        val skirt = Wardrobe.dress("female", body, sit.outfit).garments.first { it.dye == Wardrobe.Dye.BOTTOM && it.mesh.slack != null }.mesh
        val worn = PoseSceneEngine.wear(sit, skirt).vertices
        val joints = PoseSceneEngine.jointPositions(sit)
        val hip = joints.getValue("hip_R"); val knee = joints.getValue("knee_R")
        val highest = (0 until worn.size / 3).filter { worn[it * 3 + 2] > (hip.z + knee.z) / 2 }.maxOf { worn[it * 3 + 1] }
        assertThat(highest).isLessThan(maxOf(hip.y, knee.y) + 0.16f)
        // Standing, it hangs as it was cut.
        val stand = SceneFigure(1)
        val low = PoseSceneEngine.wear(stand, skirt).vertices.filterIndexed { i, _ -> i % 3 == 1 }.min()
        val pelvis = PoseSceneEngine.jointPositions(stand).getValue("pelvis").y
        assertThat(low - pelvis).isWithin(0.01f).of(-0.42f)
    }

    @Test
    fun theBodyDoesNotComeThroughTheClothes_inAnyPose() {
        val worst = HashMap<String, Int>()
        for (p in listOf(OutfitPreset.SAILOR, OutfitPreset.KNIT, OutfitPreset.CASUAL, OutfitPreset.HOODIE, OutfitPreset.BLAZER_SKIRT, OutfitPreset.COAT)) {
            // Everything red, so that only the suit is bluish.
            val red = ClothColor.RED
            val o = p.outfit.copy(topColor = red, bottomColor = red, outerColor = red, sockColor = red, shoeColor = red)
            for (pose in ScenePoses.entries) for (yaw in listOf(0f, 90f, 180f, 270f)) {
                val f = SceneFigure(1, pose.rotations, outfit = o)
                val joints = PoseSceneEngine.jointPositions(f)
                val at = joints.getValue("pelvis")
                // With the knees up, the open hem of a skirt faces the viewer in front: that is no hole.
                val kneesUp = listOf("L", "R").any { joints.getValue("knee_$it").y > joints.getValue("hip_$it").y + 0.1f }
                if (o.bottom.skirt && kneesUp && yaw == 0f) continue
                // From above, where a skirt cannot be looked under.
                val scene = PoseScene(listOf(f), camera = SceneCamera(yaw, 55f, 0f, at.x, at.y, at.z, 1f), showGrid = false, showShadow = false, showFace = false, showFaceGuide = false)
                val holes = PoseSceneRenderer.render(scene, 200, 200).pixels.count { c -> val r = c shr 16 and 255; val b = c and 255; c != 0 && r > 95 && b > r * 1.06f }
                worst.merge("$p $pose $yaw", holes, Int::plus)
            }
        }
        val bad = worst.filterValues { it > 12 }
        assertWithMessage(bad.toString()).that(bad).isEmpty()
    }

    @Test
    fun clothesShowInEveryStyle_coloursToo_andTheFigureCanStillBeTapped() {
        fun picture(o: Outfit, style: SceneStyle) = PoseSceneRenderer.render(PoseScene(listOf(SceneFigure(7, outfit = o)), style = style, showGrid = false, showShadow = false).framed(), 200, 200)
        fun changed(a: RenderedScene, b: RenderedScene) = a.pixels.indices.count { a.pixels[it] != b.pixels[it] }
        for (style in SceneStyle.entries) for (p in OutfitPreset.entries.drop(1)) {
            assertWithMessage("$style $p").that(changed(picture(p.outfit, style), picture(Outfit(), style))).isGreaterThan(150)
        }
        val a = OutfitPreset.CASUAL.outfit
        assertThat(changed(picture(a, SceneStyle.SOLID), picture(a.copy(topColor = ClothColor.RED), SceneStyle.SOLID))).isGreaterThan(300)
        assertThat(picture(a, SceneStyle.SOLID).objectAt(0.5f, 0.4f)).isEqualTo(7)
    }

    @Test
    fun scenesSavedBeforeClothes_openWithoutThem_andClothesAreSaved() {
        assertThat(PoseScene.decode("""{"figures":[{"id":3}]}""").figures.single().outfit).isEqualTo(Outfit())
        val scene = PoseScene(listOf(SceneFigure(1, outfit = OutfitPreset.KNIT.outfit)))
        assertThat(PoseScene.decode(scene.encode())).isEqualTo(scene)
    }
}
