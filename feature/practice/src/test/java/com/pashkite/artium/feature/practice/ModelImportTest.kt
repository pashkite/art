package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelImportTest {
    private val cube = """
        # a box 2 wide, 4 high, 1 deep
        ${(0 until 8).joinToString("\n") { "v ${if (it and 1 == 0) -1 else 1} ${if (it and 2 == 0) 0 else 4} ${if (it and 4 == 0) 0 else 1}" }}
        f 1 3 4 2
        f 5 6 8 7
        f 1 2 6 5
        f 3 7 8 4
        f 1 5 7 3
        f 2 4 8 6
    """.trimIndent().toByteArray()

    private fun refusal(name: String, bytes: ByteArray) = assertThrows(ModelImport.Refused::class.java) { ModelImport.read(name, bytes) }.message!!

    /** Two triangles in a node that is moved up and doubled; red paint; base64 data unless [glb]. */
    private fun gltf(glb: Boolean, extra: String = ""): ByteArray {
        val data = ByteBuffer.allocate(48 + 12).order(ByteOrder.LITTLE_ENDIAN)
        for (v in listOf(0f, 0f, 0f, 0.5f, 0f, 0f, 0.5f, 0.5f, 0f, 0f, 0.5f, 0f)) data.putFloat(v)
        for (i in listOf(0, 1, 2, 0, 2, 3)) data.putShort(i.toShort())
        val q = '"'
        val uri = if (glb) "" else ",${q}uri${q}:${q}data:application/octet-stream;base64,${Base64.getEncoder().encodeToString(data.array())}$q"
        val json = """{"asset":{"version":"2.0"}$extra,"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"children":[1],"translation":[0,1,0]},{"mesh":0,"scale":[2,2,2]}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0},"indices":1,"material":0}]}],"materials":[{"pbrMetallicRoughness":{"baseColorFactor":[1,0,0,1]}}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":4,"type":"VEC3"},{"bufferView":1,"componentType":5123,"count":6,"type":"SCALAR"}],
            "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":48},{"buffer":0,"byteOffset":48,"byteLength":12}],"buffers":[{"byteLength":60$uri}]}"""
        if (!glb) return json.toByteArray()
        val text = json.toByteArray().let { it + ByteArray((4 - it.size % 4) % 4) { 32 } }
        return ByteBuffer.allocate(12 + 8 + text.size + 8 + 60).order(ByteOrder.LITTLE_ENDIAN)
            .put("glTF".toByteArray()).putInt(2).putInt(28 + text.size + 60)
            .putInt(text.size).putInt(0x4E4F534A).put(text).putInt(60).putInt(0x004E4942).put(data.array()).array()
    }

    @Test
    fun obj_keepsItsProportions_andItsEdges() {
        val m = ModelImport.read("Box.OBJ", cube)
        assertThat(m.name).isEqualTo("Box")
        assertThat(m.triangleCount).isEqualTo(12)
        assertThat(m.height / m.width).isWithin(0.001f).of(2f)
        assertThat(m.height / m.depth).isWithin(0.001f).of(4f)
        // Six flat faces, none sharing a corner with another, neighbours told apart.
        assertThat(m.vertexCount).isEqualTo(24)
        assertThat(m.parts.toSet().size).isAtLeast(3)
        for (i in 0 until m.vertexCount) assertThat(m.positions[i * 3 + 1]).isIn(listOf(0f, 1f))
    }

    @Test
    fun gltf_appliesNodes_readsColour_andBelievesItsMetres() {
        for (glb in listOf(true, false)) {
            val m = ModelImport.read(if (glb) "a.glb" else "a.gltf", gltf(glb))
            assertThat(m.triangleCount).isEqualTo(2)
            assertThat(m.colors.toSet()).containsExactly(0xFF0000)
            // 0.5 doubled is one metre.
            assertThat(m.height).isWithin(0.001f).of(1.12f)
        }
    }

    @Test
    fun stl_inBothForms_standsUp() {
        val text = "solid x\nfacet normal 0 0 0\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 0 3\nendloop\nendfacet\nendsolid".toByteArray()
        val binary = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN).apply { putInt(80, 1); listOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 3f).forEachIndexed { i, v -> putFloat(96 + i * 4, v) } }.array()
        for (b in listOf(text, binary)) assertThat(ModelImport.read("x.stl", b).run { height / width }).isWithin(0.01f).of(3f)
    }

    @Test
    fun filesThatCannotBeUsed_areRefusedWithAReason() {
        assertThat(refusal("a.fbx", "Kaydara FBX Binary".toByteArray())).contains("GLB")
        assertThat(refusal("a.png", ByteArray(300) { it.toByte() })).contains("3D 파일이 아닙니다")
        assertThat(refusal("a.gltf", gltf(false, ""","extensionsRequired":["KHR_draco_mesh_compression"]"""))).contains("압축")
        assertThat(refusal("a.glb", gltf(true).copyOf(90))).contains("손상")
        assertThat(refusal("a.obj", "v 0 0 0\nv 1 1 1\nf 1 2 9".toByteArray())).contains("손상")
        assertThat(refusal("a.obj", "v 0 0 0\nv 1 1 1\n".toByteArray())).contains("면이 없습니다")
        assertThat(refusal("a.gltf", String(gltf(false)).replace(Regex("data:[^\"]+"), "scene.bin").toByteArray())).contains("여러 파일")
    }

    @Test
    fun hugeModels_areMadeLighter_andStayWhole() {
        val n = 260
        val sb = StringBuilder()
        for (j in 0..n) for (i in 0..n) sb.append("v ${i / n.toFloat()} ${0.1 * kotlin.math.sin(i * 0.1) * kotlin.math.cos(j * 0.1)} ${j / n.toFloat()}\n")
        for (j in 0 until n) for (i in 0 until n) { val a = j * (n + 1) + i + 1; sb.append("f $a ${a + n + 1} ${a + n + 2} ${a + 1}\n") }
        val m = ModelImport.read("sea.obj", sb.toString().toByteArray())
        assertThat(m.triangleCount).isAtMost(SceneModel.MAX_TRIANGLES)
        assertThat(m.triangleCount).isGreaterThan(20_000)
        assertThat(m.vertexCount).isAtMost(SceneModel.MAX_VERTICES)
        assertThat(m.width / m.depth).isWithin(0.01f).of(1f)
        assertThat(m.normals.all { it.isFinite() }).isTrue()
    }

    @Test
    fun aModel_isStored_drawn_andTapped() {
        val dir = java.nio.file.Files.createTempDirectory("models").toFile()
        val store = SceneModelStore(dir)
        val m = ModelImport.read("Box.obj", cube)
        val id = store.save(m.encode()).id
        assertThat(store.list().single().name).isEqualTo("Box")
        val again = SceneModel.decode(checkNotNull(store.bytes(id)))
        for (i in m.positions.indices) assertThat(again.positions[i]).isWithin(0.0001f).of(m.positions[i])
        assertThat(again.triangles).isEqualTo(m.triangles)
        assertThrows(Exception::class.java) { SceneModel.decode(store.bytes(id)!!.copyOf(60)) }

        fun draw(p: SceneProp, style: SceneStyle = SceneStyle.SOLID) = PoseSceneRenderer.render(PoseScene(emptyList(), listOf(p), showGrid = false, showShadow = false, style = style).framed(), 200, 200)
        val prop = SceneProp(5, PropKind.MODEL, model = id, width = 0.5f, height = 1f, depth = 0.25f)
        val stands = draw(prop)
        assertThat(stands.objectAt(0.5f, 0.5f)).isEqualTo(5)
        val lying = draw(prop.copy(pitchDeg = 90f)).pixels
        assertWithMessage("lying down it covers other pixels").that(lying.indices.count { lying[it] != stands.pixels[it] }).isGreaterThan(500)
        // In line drawings the edges between its faces show, not only the outline.
        val lines = draw(prop, SceneStyle.LINE).pixels.count { it != 0 }
        assertThat(lines).isGreaterThan(300)
        // Without its model the scene still opens, with a box in its place.
        assertThat(draw(prop.copy(model = "0123456789abcdef01234567")).objectAt(0.5f, 0.5f)).isEqualTo(5)
        assertThat(PoseScene.decode(PoseScene(props = listOf(prop)).encode()).props.single()).isEqualTo(prop)
    }
}
