package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import com.pashkite.artium.core.model.ArtiumJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
}

@Serializable
data class JointLimits(
    val minXDeg: Float = -90f,
    val maxXDeg: Float = 90f,
    val minYDeg: Float = -60f,
    val maxYDeg: Float = 60f,
    val minZDeg: Float = -90f,
    val maxZDeg: Float = 90f,
)

@Serializable
data class ArticulatedJoint(
    val id: String,
    val nameKo: String,
    val parentId: String?,
    val localOffset: Vec3,
    val rotXDeg: Float = 0f,
    val rotYDeg: Float = 0f,
    val rotZDeg: Float = 0f,
    val limits: JointLimits = JointLimits(),
    val radius: Float = 0.06f,
) {
    fun withClampedRotation(rx: Float, ry: Float, rz: Float): ArticulatedJoint = copy(
        rotXDeg = rx.coerceIn(limits.minXDeg, limits.maxXDeg),
        rotYDeg = ry.coerceIn(limits.minYDeg, limits.maxYDeg),
        rotZDeg = rz.coerceIn(limits.minZDeg, limits.maxZDeg),
    )
}

@Serializable
enum class CameraViewPreset(val labelKo: String, val yawDeg: Float, val pitchDeg: Float) {
    FRONT("정면", 0f, 8f),
    THREE_QUARTER("3/4 측면", 35f, 12f),
    SIDE("측면", 90f, 8f),
    BACK("후면", 180f, 8f),
    TOP("부감(위)", 0f, 70f),
}

@Serializable
data class MannequinCamera(
    val yawDeg: Float = 25f,
    val pitchDeg: Float = 10f,
    val distance: Float = 3.2f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val orthographic: Boolean = false,
    val lightAzimuthDeg: Float = 45f,
    val lightElevationDeg: Float = 55f,
    val showFloorShadow: Boolean = true,
)

@Serializable
data class MannequinPosePreset(
    val id: String,
    val nameKo: String,
    val jointRotations: Map<String, Vec3>,
)

/**
 * Pure-Kotlin 3D Articulated Mannequin Skeleton with FULL Hand/Finger Rigging (BENCHMARK B09; UI14).
 * Includes pelvis, spine, chest, neck, head, limbs, AND 5 fingers × 3 phalanges per hand (52 joints total),
 * physiological rotation limits, 20 built-in pose presets, JSON save/load, and a software solid-body renderer
 * (ADR-0006: no OpenGL surface; the CPU rasteriser is fast enough at preview size and runs in JVM tests).
 */
object Mannequin3DEngine {

    private data class Finger(val id: String, val nameKo: String, val knuckle: Vec3, val first: Float, val second: Float)

    /** Joints of the male figure; its rest positions are those of tools/mannequin/build_figures.py. */
    fun createDefaultSkeleton(): List<ArticulatedJoint> = buildList {
        add(ArticulatedJoint("pelvis", "골반", null, Vec3(0f, 0f, 0f), radius = 0.14f))
        add(ArticulatedJoint("spine", "허리", "pelvis", Vec3(0f, 0.25f, 0f), limits = JointLimits(-45f, 45f, -35f, 35f, -30f, 30f), radius = 0.12f))
        add(ArticulatedJoint("chest", "흉곽", "spine", Vec3(0f, 0.28f, 0f), limits = JointLimits(-30f, 35f, -30f, 30f, -25f, 25f), radius = 0.15f))
        add(ArticulatedJoint("neck", "목", "chest", Vec3(0f, 0.19f, 0f), limits = JointLimits(-45f, 50f, -65f, 65f, -35f, 35f), radius = 0.07f))
        add(ArticulatedJoint("head", "머리", "neck", Vec3(0f, 0.155f, 0f), limits = JointLimits(-35f, 40f, -50f, 50f, -25f, 25f), radius = 0.12f))

        for (side in listOf("L" to -1f, "R" to 1f)) {
            val s = side.first
            val sign = side.second
            // The figure faces +z, so its own right side is at -x: "L"/"R" in the ids are as seen by the viewer
            // (kept, because saved poses use them), the names shown are the figure's own sides.
            val sideKo = if (s == "L") "오른" else "왼"

            // Arms (with anatomical clavicle for shoulder elevation/shrug)
            add(ArticulatedJoint("clavicle_$s", "${sideKo}쇄골", "chest", Vec3(sign * 0.08f, 0.14f, 0f), limits = JointLimits(-20f, 20f, -25f, 25f, -25f, 30f), radius = 0.06f))
            add(ArticulatedJoint("shoulder_$s", "${sideKo}어깨", "clavicle_$s", Vec3(sign * 0.135f, 0f, 0f), limits = JointLimits(-170f, 170f, -90f, 90f, -150f, 150f), radius = 0.08f))
            add(ArticulatedJoint("elbow_$s", "${sideKo}팔꿈치", "shoulder_$s", Vec3(sign * 0.035f, -0.30f, 0f), limits = JointLimits(-145f, 0f, -20f, 20f, -10f, 10f), radius = 0.06f))
            add(ArticulatedJoint("wrist_$s", "${sideKo}손목", "elbow_$s", Vec3(sign * 0.018f, -0.27f, 0f), limits = JointLimits(-70f, 70f, -45f, 45f, -35f, 35f), radius = 0.045f))

            // 5 Fingers × 3 phalanges per hand (B09 hand/finger rig requirement!)
            val fingers = listOf(
                // Knuckle from the wrist (x away from the body), then the lengths of the first two bones.
                Finger("thumb", "엄지", Vec3(-0.036f, -0.040f, -0.020f), 0.036f, 0.028f),
                Finger("index", "검지", Vec3(-0.034f, -0.094f, 0.002f), 0.040f, 0.026f),
                Finger("middle", "중지", Vec3(-0.011f, -0.098f, 0.004f), 0.045f, 0.029f),
                Finger("ring", "약지", Vec3(0.012f, -0.095f, 0.002f), 0.041f, 0.027f),
                Finger("pinky", "새끼", Vec3(0.034f, -0.086f, -0.002f), 0.032f, 0.021f),
            )
            for ((fId, fKo, knuckle, first, second) in fingers) {
                val baseId = "${fId}_1_$s"
                val midId = "${fId}_2_$s"
                val tipId = "${fId}_3_$s"
                val baseOffset = Vec3(sign * knuckle.x, knuckle.y, knuckle.z)
                add(ArticulatedJoint(baseId, "${sideKo}$fKo 기절", "wrist_$s", baseOffset, limits = JointLimits(0f, 90f, -15f, 15f, -20f, 20f), radius = 0.014f))
                add(ArticulatedJoint(midId, "${sideKo}$fKo 중절", baseId, Vec3(0f, -first, 0f), limits = JointLimits(0f, 105f, 0f, 0f, 0f, 0f), radius = 0.012f))
                add(ArticulatedJoint(tipId, "${sideKo}$fKo 말절", midId, Vec3(0f, -second, 0f), limits = JointLimits(0f, 80f, 0f, 0f, 0f, 0f), radius = 0.010f))
            }

            // Legs
            add(ArticulatedJoint("hip_$s", "${sideKo}고관절", "pelvis", Vec3(sign * 0.10f, -0.06f, 0f), limits = JointLimits(-120f, 45f, -45f, 45f, -45f, 45f), radius = 0.09f))
            add(ArticulatedJoint("knee_$s", "${sideKo}무릎", "hip_$s", Vec3(0f, -0.45f, 0f), limits = JointLimits(0f, 145f, 0f, 0f, 0f, 0f), radius = 0.07f))
            add(ArticulatedJoint("ankle_$s", "${sideKo}발목", "knee_$s", Vec3(0f, -0.42f, 0f), limits = JointLimits(-45f, 55f, -20f, 20f, -25f, 25f), radius = 0.055f))
            add(ArticulatedJoint("foot_$s", "${sideKo}발끝", "ankle_$s", Vec3(0f, -0.05f, 0.14f), limits = JointLimits(-30f, 45f, 0f, 0f, 0f, 0f), radius = 0.045f))
        }
    }

    /**
     * 20 built-in pose presets (PRODUCT_SPEC §69).
     */
    val PRESETS: List<MannequinPosePreset> = listOf(
        MannequinPosePreset("pose_01", "기본 정면 서기", emptyMap()),
        MannequinPosePreset("pose_02", "콘트라포스토", mapOf("pelvis" to Vec3(0f, 8f, -8f), "chest" to Vec3(0f, -8f, 7f), "knee_R" to Vec3(15f, 0f, 0f))),
        MannequinPosePreset("pose_03", "걷기", mapOf("hip_L" to Vec3(-28f, 0f, 0f), "hip_R" to Vec3(22f, 0f, 0f), "shoulder_L" to Vec3(24f, 0f, 0f), "shoulder_R" to Vec3(-22f, 0f, 0f))),
        MannequinPosePreset("pose_04", "달리기", mapOf("spine" to Vec3(18f, 0f, 0f), "hip_L" to Vec3(-65f, 0f, 0f), "knee_L" to Vec3(45f, 0f, 0f), "hip_R" to Vec3(35f, 0f, 0f), "elbow_L" to Vec3(-95f, 0f, 0f), "elbow_R" to Vec3(-95f, 0f, 0f))),
        MannequinPosePreset("pose_05", "의자에 앉기", mapOf("hip_L" to Vec3(-88f, 0f, 0f), "hip_R" to Vec3(-88f, 0f, 0f), "knee_L" to Vec3(88f, 0f, 0f), "knee_R" to Vec3(88f, 0f, 0f))),
        MannequinPosePreset("pose_06", "웅크리기", mapOf("spine" to Vec3(35f, 0f, 0f), "hip_L" to Vec3(-110f, 0f, 0f), "knee_L" to Vec3(125f, 0f, 0f), "hip_R" to Vec3(-110f, 0f, 0f), "knee_R" to Vec3(125f, 0f, 0f))),
        MannequinPosePreset("pose_07", "점프 도약", mapOf("shoulder_L" to Vec3(-140f, 0f, -20f), "shoulder_R" to Vec3(-140f, 0f, 20f), "knee_L" to Vec3(55f, 0f, 0f))),
        MannequinPosePreset("pose_08", "팔짱 끼기", mapOf("shoulder_R" to Vec3(-15f, -60f, -10f), "elbow_R" to Vec3(-90f, 0f, 0f), "shoulder_L" to Vec3(-22f, 60f, 8f), "elbow_L" to Vec3(-100f, 0f, 0f))),
        MannequinPosePreset("pose_09", "손 뻗기", mapOf("shoulder_R" to Vec3(-95f, 0f, 0f), "elbow_R" to Vec3(-10f, 0f, 0f))),
        MannequinPosePreset("pose_10", "가리키기 (검지)", mapOf("shoulder_R" to Vec3(-85f, 0f, 0f), "middle_1_R" to Vec3(85f, 0f, 0f), "ring_1_R" to Vec3(85f, 0f, 0f), "pinky_1_R" to Vec3(85f, 0f, 0f))),
        MannequinPosePreset("pose_11", "주먹 쥐기", mapOf("thumb_1_R" to Vec3(55f, 0f, 0f), "index_1_R" to Vec3(85f, 0f, 0f), "middle_1_R" to Vec3(85f, 0f, 0f), "ring_1_R" to Vec3(85f, 0f, 0f), "pinky_1_R" to Vec3(85f, 0f, 0f))),
        MannequinPosePreset("pose_12", "돌아보기", mapOf("spine" to Vec3(0f, 25f, 0f), "chest" to Vec3(0f, 25f, 0f), "neck" to Vec3(0f, 45f, 0f))),
        MannequinPosePreset("pose_13", "허리에 손", mapOf("shoulder_L" to Vec3(0f, 0f, -45f), "elbow_L" to Vec3(-95f, 0f, 0f))),
        MannequinPosePreset("pose_14", "턱 괴기", mapOf("shoulder_R" to Vec3(-65f, -20f, 0f), "elbow_R" to Vec3(-125f, 0f, 0f), "head" to Vec3(12f, 0f, 8f))),
        MannequinPosePreset("pose_15", "검 들기", mapOf("shoulder_R" to Vec3(-120f, 20f, 15f), "elbow_R" to Vec3(-45f, 0f, 0f), "hip_L" to Vec3(-30f, 0f, 0f))),
        MannequinPosePreset("pose_16", "방어 자세", mapOf("shoulder_L" to Vec3(-75f, 40f, 0f), "elbow_L" to Vec3(-90f, 0f, 0f), "knee_L" to Vec3(30f, 0f, 0f), "knee_R" to Vec3(30f, 0f, 0f))),
        MannequinPosePreset("pose_17", "기지개", mapOf("spine" to Vec3(-15f, 0f, 0f), "shoulder_L" to Vec3(-155f, 0f, -15f), "shoulder_R" to Vec3(-155f, 0f, 15f))),
        MannequinPosePreset("pose_18", "무릎 꿇기", mapOf("hip_L" to Vec3(-85f, 0f, 0f), "knee_L" to Vec3(90f, 0f, 0f), "hip_R" to Vec3(10f, 0f, 0f), "knee_R" to Vec3(95f, 0f, 0f))),
        MannequinPosePreset("pose_19", "착지 포즈", mapOf("spine" to Vec3(28f, 0f, 0f), "hip_L" to Vec3(-75f, 0f, 0f), "knee_L" to Vec3(85f, 0f, 0f), "shoulder_R" to Vec3(-60f, 0f, 35f))),
        MannequinPosePreset("pose_20", "인사하기", mapOf("spine" to Vec3(42f, 0f, 0f), "neck" to Vec3(15f, 0f, 0f))),
    )

    fun applyPreset(skeleton: List<ArticulatedJoint>, preset: MannequinPosePreset): List<ArticulatedJoint> =
        skeleton.map { j ->
            val rot = preset.jointRotations[j.id] ?: Vec3(0f, 0f, 0f)
            j.withClampedRotation(rot.x, rot.y, rot.z)
        }

    fun encodePose(skeleton: List<ArticulatedJoint>): String = ArtiumJson.encodeToString(skeleton)

    fun decodePose(json: String): List<ArticulatedJoint> = ArtiumJson.decodeFromString(json)

    /**
     * Forward kinematics: each joint sits at parent position + parent world rotation × local offset, and its
     * world rotation is parent rotation × its own (X, then Y, then Z) rotation.
     */
    fun solveWorldPositions(skeleton: List<ArticulatedJoint>): Map<String, Vec3> =
        MannequinSolidRenderer.solve(skeleton).mapValues { it.value.position }

    /**
     * Renders the posed mannequin as a shaded solid body (capsules and ellipsoids, depth buffer, world-fixed
     * light, cast floor shadow, outlines) — see [MannequinSolidRenderer] and ADR-0006.
     */
    fun renderToBitmap(
        skeleton: List<ArticulatedJoint>,
        camera: MannequinCamera,
        widthPx: Int = 512,
        heightPx: Int = 512,
    ): Bitmap {
        val pixels = MannequinSolidRenderer.renderPixels(skeleton, camera, widthPx, heightPx)
        return Bitmap.createBitmap(pixels, widthPx, heightPx, Bitmap.Config.ARGB_8888)
    }
}
