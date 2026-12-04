package com.pashkite.artium.feature.practice

import com.pashkite.artium.core.model.ArtiumJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length(): Float = sqrt(dot(this))
    fun normalized(): Vec3 {
        val l = length()
        return if (l < 1e-9f) Vec3(0f, 1f, 0f) else this * (1f / l)
    }

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
    }
}

/** Row-major 3x3 rotation matrix. */
class Mat3(val m: FloatArray) {
    operator fun times(o: Mat3): Mat3 {
        val r = FloatArray(9)
        for (i in 0..2) for (j in 0..2) {
            r[i * 3 + j] = m[i * 3] * o.m[j] + m[i * 3 + 1] * o.m[3 + j] + m[i * 3 + 2] * o.m[6 + j]
        }
        return Mat3(r)
    }

    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    /** Column [i]: where the local X (0), Y (1) or Z (2) axis points in world space. */
    fun axis(i: Int) = Vec3(m[i], m[3 + i], m[6 + i])

    companion object {
        val IDENTITY = Mat3(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f))

        /** R = Rz * Ry * Rx: a vector is rotated about X first, then Y, then Z (degrees). */
        fun euler(xDeg: Float, yDeg: Float, zDeg: Float): Mat3 {
            val x = Math.toRadians(xDeg.toDouble())
            val y = Math.toRadians(yDeg.toDouble())
            val z = Math.toRadians(zDeg.toDouble())
            val cx = cos(x).toFloat(); val sx = sin(x).toFloat()
            val cy = cos(y).toFloat(); val sy = sin(y).toFloat()
            val cz = cos(z).toFloat(); val sz = sin(z).toFloat()
            val rx = Mat3(floatArrayOf(1f, 0f, 0f, 0f, cx, -sx, 0f, sx, cx))
            val ry = Mat3(floatArrayOf(cy, 0f, sy, 0f, 1f, 0f, -sy, 0f, cy))
            val rz = Mat3(floatArrayOf(cz, -sz, 0f, sz, cz, 0f, 0f, 0f, 1f))
            return rz * (ry * rx)
        }
    }
}

@Serializable
data class JointLimits(
    val minXDeg: Float = -90f,
    val maxXDeg: Float = 90f,
    val minYDeg: Float = -60f,
    val maxYDeg: Float = 60f,
    val minZDeg: Float = -90f,
    val maxZDeg: Float = 90f,
) {
    fun contains(x: Float, y: Float, z: Float): Boolean =
        x in minXDeg..maxXDeg && y in minYDeg..maxYDeg && z in minZDeg..maxZDeg
}

/**
 * One joint of the mannequin. [localOffset] is where this joint sits relative to its parent, in the
 * parent's frame; this joint's rotation turns everything below it. [bindRotDeg] is a fixed frame
 * rotation applied before the user rotation (used so a hand's fingers curl toward its palm).
 */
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
    val bindRotDeg: Vec3 = Vec3.ZERO,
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
    val showJointAxes: Boolean = true,
)

/** Basic body proportions (PRODUCT_SPEC §3D "기본 비례 조절"); each factor is clamped to 0.75..1.3. */
@Serializable
data class MannequinProportions(
    val headSize: Float = 1f,
    val shoulderWidth: Float = 1f,
    val torsoLength: Float = 1f,
    val armLength: Float = 1f,
    val legLength: Float = 1f,
) {
    fun clamped() = MannequinProportions(
        headSize.coerceIn(MIN, MAX),
        shoulderWidth.coerceIn(MIN, MAX),
        torsoLength.coerceIn(MIN, MAX),
        armLength.coerceIn(MIN, MAX),
        legLength.coerceIn(MIN, MAX),
    )

    companion object {
        const val MIN = 0.75f
        const val MAX = 1.3f
    }
}

@Serializable
data class MannequinPosePreset(
    val id: String,
    val nameKo: String,
    val jointRotations: Map<String, Vec3>,
)

/** World transform of one joint after forward kinematics. */
data class JointTransform(val position: Vec3, val rotation: Mat3)

/**
 * Self-made articulated mannequin with finger rigging (BENCHMARK B09; UI14; PRODUCT_SPEC §3D).
 *
 * Coordinates: +Y up, the figure faces +Z, its left side is +X (so in the front view its left hand
 * is on the viewer's right). Rotations are degrees about the joint's local axes, applied X, then Y,
 * then Z. Sign conventions follow from that: flexion of hip, shoulder and elbow is negative X
 * (the limb swings forward), knee flexion is positive X (the shin swings back), spine/neck flexion
 * is positive X (bend forward), finger flexion is positive X (curl toward the palm).
 */
object Mannequin3DEngine {

    private val FINGERS = listOf(
        Triple("thumb", "엄지", -0.04f),
        Triple("index", "검지", -0.02f),
        Triple("middle", "중지", 0.0f),
        Triple("ring", "약지", 0.02f),
        Triple("pinky", "새끼", 0.04f),
    )

    fun createDefaultSkeleton(proportions: MannequinProportions = MannequinProportions()): List<ArticulatedJoint> {
        val p = proportions.clamped()
        return buildList {
            add(ArticulatedJoint("pelvis", "골반", null, Vec3.ZERO, limits = JointLimits(-30f, 30f, -45f, 45f, -30f, 30f), radius = 0.14f))
            add(ArticulatedJoint("spine", "허리", "pelvis", Vec3(0f, 0.25f * p.torsoLength, 0f), limits = JointLimits(-30f, 45f, -35f, 35f, -30f, 30f), radius = 0.12f))
            add(ArticulatedJoint("chest", "흉곽", "spine", Vec3(0f, 0.28f * p.torsoLength, 0f), limits = JointLimits(-25f, 30f, -30f, 30f, -25f, 25f), radius = 0.15f))
            add(ArticulatedJoint("neck", "목", "chest", Vec3(0f, 0.20f * p.torsoLength, 0f), limits = JointLimits(-45f, 50f, -65f, 65f, -35f, 35f), radius = 0.07f))
            add(ArticulatedJoint("head", "머리", "neck", Vec3(0f, 0.18f * p.headSize, 0f), limits = JointLimits(-35f, 40f, -50f, 50f, -25f, 25f), radius = 0.12f * p.headSize))

            for ((s, sign) in listOf("L" to 1f, "R" to -1f)) {
                val sideKo = if (s == "L") "왼" else "오른"
                // Z rotation moves a hanging limb toward +X, so outward (abduction) is +Z on the left, -Z on the right.
                fun zLimits(outward: Float, inward: Float) = if (sign > 0) -inward to outward else -outward to inward
                val (clMin, clMax) = zLimits(30f, 10f)
                val (shMin, shMax) = zLimits(180f, 40f)
                val (hipMin, hipMax) = zLimits(45f, 25f)

                add(ArticulatedJoint("clavicle_$s", "${sideKo}쇄골", "chest", Vec3(sign * 0.08f * p.shoulderWidth, 0.14f * p.torsoLength, 0f), limits = JointLimits(-20f, 20f, -25f, 25f, clMin, clMax), radius = 0.06f))
                add(ArticulatedJoint("shoulder_$s", "${sideKo}어깨", "clavicle_$s", Vec3(sign * 0.14f * p.shoulderWidth, 0f, 0f), limits = JointLimits(-180f, 60f, -90f, 90f, shMin, shMax), radius = 0.08f))
                add(ArticulatedJoint("elbow_$s", "${sideKo}팔꿈치", "shoulder_$s", Vec3(sign * 0.04f, -0.28f * p.armLength, 0f), limits = JointLimits(-145f, 0f, -90f, 90f, 0f, 0f), radius = 0.06f))
                add(ArticulatedJoint("wrist_$s", "${sideKo}손목", "elbow_$s", Vec3(0f, -0.26f * p.armLength, 0f), limits = JointLimits(-70f, 70f, -45f, 45f, -35f, 35f), radius = 0.045f, bindRotDeg = Vec3(0f, sign * 90f, 0f)))

                // 5 fingers x 3 phalanges per hand (B09). In the wrist frame the fingers spread along local X
                // (thumb toward the front of the body) and curl about local X toward the palm.
                for ((fId, fKo, fOff) in FINGERS) {
                    val baseId = "${fId}_1_$s"
                    val midId = "${fId}_2_$s"
                    val tipId = "${fId}_3_$s"
                    add(ArticulatedJoint(baseId, "${sideKo}$fKo 기절", "wrist_$s", Vec3(sign * fOff, -0.07f, 0f), limits = JointLimits(0f, 90f, -15f, 15f, -20f, 20f), radius = 0.014f))
                    add(ArticulatedJoint(midId, "${sideKo}$fKo 중절", baseId, Vec3(0f, -0.035f, 0f), limits = JointLimits(0f, 105f, 0f, 0f, 0f, 0f), radius = 0.012f))
                    add(ArticulatedJoint(tipId, "${sideKo}$fKo 말절", midId, Vec3(0f, -0.028f, 0f), limits = JointLimits(0f, 80f, 0f, 0f, 0f, 0f), radius = 0.010f))
                }

                add(ArticulatedJoint("hip_$s", "${sideKo}고관절", "pelvis", Vec3(sign * 0.12f, -0.06f, 0f), limits = JointLimits(-125f, 30f, -45f, 45f, hipMin, hipMax), radius = 0.09f))
                add(ArticulatedJoint("knee_$s", "${sideKo}무릎", "hip_$s", Vec3(0f, -0.42f * p.legLength, 0f), limits = JointLimits(0f, 145f, 0f, 0f, 0f, 0f), radius = 0.07f))
                add(ArticulatedJoint("ankle_$s", "${sideKo}발목", "knee_$s", Vec3(0f, -0.40f * p.legLength, 0f), limits = JointLimits(-20f, 50f, -20f, 20f, -25f, 25f), radius = 0.055f))
                add(ArticulatedJoint("foot_$s", "${sideKo}발끝", "ankle_$s", Vec3(0f, -0.05f, 0.14f), limits = JointLimits(-30f, 45f, 0f, 0f, 0f, 0f), radius = 0.045f))
            }
        }
    }

    /** Rebuilds the skeleton with new proportions, keeping every joint's rotation. */
    fun applyProportions(skeleton: List<ArticulatedJoint>, proportions: MannequinProportions): List<ArticulatedJoint> {
        val rotations = skeleton.associate { it.id to Vec3(it.rotXDeg, it.rotYDeg, it.rotZDeg) }
        return createDefaultSkeleton(proportions).map { j ->
            val r = rotations[j.id] ?: return@map j
            j.withClampedRotation(r.x, r.y, r.z)
        }
    }

    /**
     * 20 built-in pose presets (PRODUCT_SPEC §3D). Every value lies inside its joint's limits
     * (verified by tests), so applying a preset never silently clamps it into a different pose.
     */
    val PRESETS: List<MannequinPosePreset> = listOf(
        MannequinPosePreset("pose_01", "기본 정면 서기", mapOf("shoulder_L" to Vec3(0f, 0f, 8f), "shoulder_R" to Vec3(0f, 0f, -8f))),
        MannequinPosePreset("pose_02", "콘트라포스토", mapOf("pelvis" to Vec3(0f, 8f, -8f), "chest" to Vec3(0f, -8f, 7f), "hip_R" to Vec3(-10f, 0f, 0f), "knee_R" to Vec3(18f, 0f, 0f), "shoulder_L" to Vec3(0f, 0f, 8f), "shoulder_R" to Vec3(0f, 0f, -8f))),
        MannequinPosePreset("pose_03", "걷기", mapOf("hip_L" to Vec3(-25f, 0f, 0f), "knee_L" to Vec3(10f, 0f, 0f), "hip_R" to Vec3(20f, 0f, 0f), "knee_R" to Vec3(25f, 0f, 0f), "ankle_R" to Vec3(15f, 0f, 0f), "shoulder_L" to Vec3(20f, 0f, 6f), "shoulder_R" to Vec3(-22f, 0f, -6f), "elbow_R" to Vec3(-20f, 0f, 0f), "elbow_L" to Vec3(-10f, 0f, 0f))),
        MannequinPosePreset("pose_04", "달리기", mapOf("spine" to Vec3(15f, 0f, 0f), "hip_L" to Vec3(-70f, 0f, 0f), "knee_L" to Vec3(80f, 0f, 0f), "hip_R" to Vec3(25f, 0f, 0f), "knee_R" to Vec3(70f, 0f, 0f), "shoulder_L" to Vec3(40f, 0f, 8f), "elbow_L" to Vec3(-90f, 0f, 0f), "shoulder_R" to Vec3(-50f, 0f, -8f), "elbow_R" to Vec3(-90f, 0f, 0f))),
        MannequinPosePreset("pose_05", "의자에 앉기", mapOf("hip_L" to Vec3(-90f, 0f, 0f), "hip_R" to Vec3(-90f, 0f, 0f), "knee_L" to Vec3(90f, 0f, 0f), "knee_R" to Vec3(90f, 0f, 0f), "shoulder_L" to Vec3(-20f, 0f, 5f), "elbow_L" to Vec3(-60f, 0f, 0f), "shoulder_R" to Vec3(-20f, 0f, -5f), "elbow_R" to Vec3(-60f, 0f, 0f))),
        MannequinPosePreset("pose_06", "웅크리기", mapOf("spine" to Vec3(30f, 0f, 0f), "chest" to Vec3(15f, 0f, 0f), "hip_L" to Vec3(-120f, 0f, 10f), "knee_L" to Vec3(140f, 0f, 0f), "hip_R" to Vec3(-120f, 0f, -10f), "knee_R" to Vec3(140f, 0f, 0f), "ankle_L" to Vec3(-20f, 0f, 0f), "ankle_R" to Vec3(-20f, 0f, 0f), "shoulder_L" to Vec3(-60f, 0f, 0f), "elbow_L" to Vec3(-60f, 0f, 0f), "shoulder_R" to Vec3(-60f, 0f, 0f), "elbow_R" to Vec3(-60f, 0f, 0f))),
        MannequinPosePreset("pose_07", "점프 도약", mapOf("spine" to Vec3(-10f, 0f, 0f), "shoulder_L" to Vec3(0f, 0f, 150f), "shoulder_R" to Vec3(0f, 0f, -150f), "hip_L" to Vec3(-40f, 0f, 0f), "knee_L" to Vec3(70f, 0f, 0f), "hip_R" to Vec3(10f, 0f, 0f), "knee_R" to Vec3(30f, 0f, 0f), "ankle_L" to Vec3(40f, 0f, 0f), "ankle_R" to Vec3(40f, 0f, 0f))),
        MannequinPosePreset("pose_08", "팔짱 끼기", mapOf("shoulder_L" to Vec3(-90f, -40f, 90f), "elbow_L" to Vec3(-105f, 0f, 0f), "shoulder_R" to Vec3(-90f, 40f, -90f), "elbow_R" to Vec3(-95f, 0f, 0f))),
        MannequinPosePreset("pose_09", "손 뻗기", mapOf("shoulder_R" to Vec3(-90f, 0f, 0f), "elbow_R" to Vec3(-10f, 0f, 0f), "shoulder_L" to Vec3(0f, 0f, 8f))),
        MannequinPosePreset("pose_10", "가리키기 (검지)", mapOf("shoulder_R" to Vec3(-85f, 0f, 0f), "thumb_1_R" to Vec3(45f, 0f, 0f), "middle_1_R" to Vec3(85f, 0f, 0f), "middle_2_R" to Vec3(95f, 0f, 0f), "ring_1_R" to Vec3(85f, 0f, 0f), "ring_2_R" to Vec3(95f, 0f, 0f), "pinky_1_R" to Vec3(85f, 0f, 0f), "pinky_2_R" to Vec3(95f, 0f, 0f), "shoulder_L" to Vec3(0f, 0f, 8f))),
        MannequinPosePreset("pose_11", "주먹 쥐기", mapOf("shoulder_R" to Vec3(-30f, 0f, 0f), "elbow_R" to Vec3(-90f, 0f, 0f), "thumb_1_R" to Vec3(55f, 0f, 0f), "thumb_2_R" to Vec3(40f, 0f, 0f), "index_1_R" to Vec3(85f, 0f, 0f), "index_2_R" to Vec3(100f, 0f, 0f), "index_3_R" to Vec3(60f, 0f, 0f), "middle_1_R" to Vec3(85f, 0f, 0f), "middle_2_R" to Vec3(100f, 0f, 0f), "middle_3_R" to Vec3(60f, 0f, 0f), "ring_1_R" to Vec3(85f, 0f, 0f), "ring_2_R" to Vec3(100f, 0f, 0f), "ring_3_R" to Vec3(60f, 0f, 0f), "pinky_1_R" to Vec3(85f, 0f, 0f), "pinky_2_R" to Vec3(100f, 0f, 0f), "pinky_3_R" to Vec3(60f, 0f, 0f))),
        MannequinPosePreset("pose_12", "돌아보기", mapOf("spine" to Vec3(0f, 20f, 0f), "chest" to Vec3(0f, 25f, 0f), "neck" to Vec3(0f, 45f, 0f), "shoulder_L" to Vec3(0f, 0f, 8f), "shoulder_R" to Vec3(0f, 0f, -8f))),
        MannequinPosePreset("pose_13", "허리에 손", mapOf("shoulder_L" to Vec3(0f, -60f, 20f), "elbow_L" to Vec3(-55f, -30f, 0f), "shoulder_R" to Vec3(0f, 60f, -20f), "elbow_R" to Vec3(-55f, 30f, 0f))),
        MannequinPosePreset("pose_14", "턱 괴기", mapOf("spine" to Vec3(15f, 0f, 0f), "shoulder_R" to Vec3(-110f, 10f, -40f), "elbow_R" to Vec3(-115f, 10f, 0f), "head" to Vec3(10f, 0f, -8f), "shoulder_L" to Vec3(-30f, 0f, 10f), "elbow_L" to Vec3(-80f, 0f, 0f))),
        MannequinPosePreset("pose_15", "검 들기", mapOf("shoulder_R" to Vec3(-120f, 0f, -20f), "elbow_R" to Vec3(-45f, 0f, 0f), "shoulder_L" to Vec3(-100f, 0f, -10f), "elbow_L" to Vec3(-60f, 0f, 0f), "hip_L" to Vec3(-30f, 0f, 0f), "knee_L" to Vec3(25f, 0f, 0f), "hip_R" to Vec3(15f, 0f, 0f), "knee_R" to Vec3(10f, 0f, 0f))),
        MannequinPosePreset("pose_16", "방어 자세", mapOf("shoulder_L" to Vec3(-70f, 0f, 0f), "elbow_L" to Vec3(-110f, 0f, 0f), "shoulder_R" to Vec3(-40f, 0f, 0f), "elbow_R" to Vec3(-120f, 0f, 0f), "hip_L" to Vec3(-25f, 0f, 10f), "knee_L" to Vec3(35f, 0f, 0f), "hip_R" to Vec3(-15f, 0f, -10f), "knee_R" to Vec3(35f, 0f, 0f), "spine" to Vec3(10f, 0f, 0f))),
        MannequinPosePreset("pose_17", "기지개", mapOf("spine" to Vec3(-15f, 0f, 0f), "shoulder_L" to Vec3(0f, 0f, 165f), "shoulder_R" to Vec3(0f, 0f, -165f), "head" to Vec3(-20f, 0f, 0f))),
        MannequinPosePreset("pose_18", "무릎 꿇기", mapOf("hip_L" to Vec3(-90f, 0f, 0f), "knee_L" to Vec3(90f, 0f, 0f), "hip_R" to Vec3(0f, 0f, 0f), "knee_R" to Vec3(90f, 0f, 0f), "ankle_R" to Vec3(45f, 0f, 0f), "shoulder_L" to Vec3(0f, 0f, 8f), "shoulder_R" to Vec3(0f, 0f, -8f))),
        MannequinPosePreset("pose_19", "착지 포즈", mapOf("spine" to Vec3(30f, 0f, 0f), "hip_L" to Vec3(-80f, 0f, 15f), "knee_L" to Vec3(100f, 0f, 0f), "hip_R" to Vec3(-30f, 0f, -20f), "knee_R" to Vec3(110f, 0f, 0f), "ankle_L" to Vec3(-15f, 0f, 0f), "shoulder_R" to Vec3(-60f, 0f, -50f), "shoulder_L" to Vec3(-20f, 0f, 30f), "elbow_L" to Vec3(-30f, 0f, 0f))),
        MannequinPosePreset("pose_20", "인사하기", mapOf("spine" to Vec3(40f, 0f, 0f), "neck" to Vec3(10f, 0f, 0f), "shoulder_L" to Vec3(-10f, 0f, 0f), "shoulder_R" to Vec3(-10f, 0f, 0f))),
    )

    fun applyPreset(skeleton: List<ArticulatedJoint>, preset: MannequinPosePreset): List<ArticulatedJoint> =
        skeleton.map { j ->
            val rot = preset.jointRotations[j.id] ?: Vec3.ZERO
            j.withClampedRotation(rot.x, rot.y, rot.z)
        }

    fun resetPose(skeleton: List<ArticulatedJoint>): List<ArticulatedJoint> = skeleton.map { it.copy(rotXDeg = 0f, rotYDeg = 0f, rotZDeg = 0f) }

    fun encodePose(skeleton: List<ArticulatedJoint>): String = ArtiumJson.encodeToString(skeleton)

    fun decodePose(json: String): List<ArticulatedJoint> = ArtiumJson.decodeFromString(json)

    /**
     * Forward kinematics with proper rotation composition: W(joint) = W(parent) * Bind * R(joint), and a
     * joint sits at parentPosition + W(parent) * localOffset. (The previous solver added Euler angles
     * along the chain, which is only correct for rotations about a single axis.)
     */
    fun solveWorldTransforms(skeleton: List<ArticulatedJoint>): Map<String, JointTransform> {
        val out = LinkedHashMap<String, JointTransform>(skeleton.size)
        for (joint in skeleton) {
            val parent = joint.parentId?.let { out[it] }
            val parentPos = parent?.position ?: Vec3.ZERO
            val parentRot = parent?.rotation ?: Mat3.IDENTITY
            val local = Mat3.euler(joint.bindRotDeg.x, joint.bindRotDeg.y, joint.bindRotDeg.z) *
                Mat3.euler(joint.rotXDeg, joint.rotYDeg, joint.rotZDeg)
            out[joint.id] = JointTransform(parentPos + parentRot * joint.localOffset, parentRot * local)
        }
        return out
    }

    fun solveWorldPositions(skeleton: List<ArticulatedJoint>): Map<String, Vec3> =
        solveWorldTransforms(skeleton).mapValues { it.value.position }
}

/** Saved poses as small JSON files in an app-private folder (PRODUCT_SPEC §3D 자세 저장/불러오기). */
class MannequinPoseStore(private val dir: File) {

    @Serializable
    data class SavedPose(
        val id: String,
        val nameKo: String,
        val savedAtMs: Long,
        val proportions: MannequinProportions,
        val joints: List<ArticulatedJoint>,
    )

    fun save(id: String, nameKo: String, joints: List<ArticulatedJoint>, proportions: MannequinProportions, nowMs: Long): SavedPose {
        dir.mkdirs()
        val pose = SavedPose(id, nameKo, nowMs, proportions, joints)
        val target = File(dir, "$id.json")
        val tmp = File(dir, "$id.json.tmp")
        tmp.writeText(ArtiumJson.encodeToString(pose))
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return pose
    }

    /** Newest first; unreadable files are skipped rather than failing the whole list. */
    fun list(): List<SavedPose> = (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
        .mapNotNull { f -> runCatching { ArtiumJson.decodeFromString<SavedPose>(f.readText()) }.getOrNull() }
        .sortedByDescending { it.savedAtMs }

    fun delete(id: String): Boolean = File(dir, "$id.json").delete()
}
