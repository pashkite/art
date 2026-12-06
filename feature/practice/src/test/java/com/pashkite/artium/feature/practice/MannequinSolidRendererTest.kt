package com.pashkite.artium.feature.practice

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

/** G03: Blender-built skinned mannequin mesh, forward kinematics, grounding and the floor shadow. */
class MannequinSolidRendererTest {
    private val skeleton = Mannequin3DEngine.createDefaultSkeleton()
    private fun preset(id: String) = Mannequin3DEngine.applyPreset(skeleton, Mannequin3DEngine.PRESETS.first { it.id == id })

    @Test
    fun bundledMesh_loads_andMatchesTheSkeletonRestPose() {
        val mesh = SkinnedMesh.bundled
        assertThat(mesh).isNotNull()
        mesh!!
        assertThat(mesh.vertexCount).isGreaterThan(5000)
        assertThat(mesh.triangleCount).isGreaterThan(10000)
        val rest = MannequinSolidRenderer.solve(skeleton)
        // Every bone in the mesh is a real joint, at the same rest position the engine computes.
        for ((i, name) in mesh.boneNames.withIndex()) {
            val p = rest[name]
            assertThat(p).isNotNull()
            assertThat(abs(p!!.position.x - mesh.restPositions[i].x)).isLessThan(1e-3f)
            assertThat(abs(p.position.y - mesh.restPositions[i].y)).isLessThan(1e-3f)
            assertThat(abs(p.position.z - mesh.restPositions[i].z)).isLessThan(1e-3f)
        }
        // Bone weights are normalised (quantised to bytes summing to 255).
        for (v in 0 until mesh.vertexCount) {
            var sum = 0
            for (k in 0 until 4) sum += mesh.boneWeights[v * 4 + k].toInt() and 0xFF
            assertThat(sum).isEqualTo(255)
        }
        // Every finger phalanx is modelled (B09 hand rig is visible, not only simulated).
        val fingerBones = mesh.boneNames.filter { it.startsWith("index_") || it.startsWith("thumb_") }
        assertThat(fingerBones).hasSize(12)
    }

    @Test
    fun skinningTheRestPose_leavesTheMeshInPlace() {
        val mesh = SkinnedMesh.bundled!!
        val tris = MannequinSolidRenderer.skin(mesh, MannequinSolidRenderer.solve(skeleton))
        val t0 = mesh.triangles[0].toInt() and 0xFFFF
        assertThat(abs(tris[0].a.x - mesh.positions[t0 * 3])).isLessThan(1e-4f)
        assertThat(abs(tris[0].a.y - mesh.positions[t0 * 3 + 1])).isLessThan(1e-4f)
    }

    @Test
    fun forwardKinematics_raisingTheShoulderSideways_bringsTheWristToShoulderHeight() {
        val raised = skeleton.map { if (it.id == "shoulder_R") it.withClampedRotation(0f, 0f, 90f) else it }
        val pose = MannequinSolidRenderer.solve(raised)
        val shoulder = pose.getValue("shoulder_R").position
        val wrist = pose.getValue("wrist_R").position
        assertThat(abs(wrist.y - shoulder.y)).isLessThan(0.06f)
        assertThat(wrist.x - shoulder.x).isGreaterThan(0.45f)
    }

    @Test
    fun skinnedArms_followThePose() {
        val standTop = MannequinSolidRenderer.buildMesh(skeleton).maxOf { maxOf(it.a.y, it.b.y, it.c.y) }
        val armsUpTop = MannequinSolidRenderer.buildMesh(preset("pose_17")).maxOf { maxOf(it.a.y, it.b.y, it.c.y) }
        // Stretching the arms overhead puts the hands well above the head.
        assertThat(armsUpTop - standTop).isGreaterThan(0.18f)
    }

    @Test
    fun everyPresetRestsOnTheFloor() {
        for (p in listOf("pose_01", "pose_05", "pose_06", "pose_18", "pose_04")) {
            val low = MannequinSolidRenderer.buildMesh(preset(p)).minOf { minOf(it.a.y, it.b.y, it.c.y) }
            assertThat(abs(low - MannequinSolidRenderer.FLOOR_Y)).isLessThan(1e-3f)
        }
    }

    @Test
    fun render_drawsAShadedBody_andACastShadowThatCanBeTurnedOff() {
        val bg = 0xFFF4F6FA.toInt()
        val shadow = 0xFFC5CAD4.toInt()
        val on = MannequinSolidRenderer.renderPixels(skeleton, MannequinCamera(), 160, 160)
        val body = on.count { it != bg && it != shadow && it != 0xFFE6E9EF.toInt() }
        assertThat(body).isGreaterThan(800)
        assertThat(on.count { it == shadow }).isGreaterThan(50)
        // Shading varies across the body (not a flat silhouette).
        assertThat(on.toSet().size).isGreaterThan(40)

        val off = MannequinSolidRenderer.renderPixels(skeleton, MannequinCamera(showFloorShadow = false), 160, 160)
        assertThat(off.count { it == shadow }).isEqualTo(0)
    }

    @Test
    fun kneesBendBackward_andElbowsBendForward_withinTheirLimits() {
        val bent = skeleton.map {
            when (it.id) {
                "knee_R" -> it.withClampedRotation(90f, 0f, 0f)
                "elbow_R" -> it.withClampedRotation(-90f, 0f, 0f)
                else -> it
            }
        }
        val pose = MannequinSolidRenderer.solve(bent)
        // The body faces +Z (the feet point that way): the shin swings behind the knee, the forearm in front of the elbow.
        assertThat(pose.getValue("ankle_R").position.z).isLessThan(pose.getValue("knee_R").position.z - 0.3f)
        assertThat(pose.getValue("wrist_R").position.z).isGreaterThan(pose.getValue("elbow_R").position.z + 0.2f)
        // The opposite directions are outside the joint limits.
        assertThat(skeleton.first { it.id == "knee_R" }.withClampedRotation(-60f, 0f, 0f).rotXDeg).isEqualTo(0f)
        assertThat(skeleton.first { it.id == "elbow_R" }.withClampedRotation(60f, 0f, 0f).rotXDeg).isEqualTo(0f)
    }
}
