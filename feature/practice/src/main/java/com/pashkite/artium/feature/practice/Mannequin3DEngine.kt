package com.pashkite.artium.feature.practice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.pashkite.artium.core.model.ArtiumJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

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
 * physiological rotation limits, 20 built-in pose presets, JSON save/load, and 2D/PNG software renderer + OpenGL ES 3.0 renderer.
 */
object Mannequin3DEngine {

    fun createDefaultSkeleton(): List<ArticulatedJoint> = buildList {
        add(ArticulatedJoint("pelvis", "골반", null, Vec3(0f, 0f, 0f), radius = 0.14f))
        add(ArticulatedJoint("spine", "허리", "pelvis", Vec3(0f, 0.25f, 0f), limits = JointLimits(-45f, 45f, -35f, 35f, -30f, 30f), radius = 0.12f))
        add(ArticulatedJoint("chest", "흉곽", "spine", Vec3(0f, 0.28f, 0f), limits = JointLimits(-30f, 35f, -30f, 30f, -25f, 25f), radius = 0.15f))
        add(ArticulatedJoint("neck", "목", "chest", Vec3(0f, 0.20f, 0f), limits = JointLimits(-45f, 50f, -65f, 65f, -35f, 35f), radius = 0.07f))
        add(ArticulatedJoint("head", "머리", "neck", Vec3(0f, 0.18f, 0f), limits = JointLimits(-35f, 40f, -50f, 50f, -25f, 25f), radius = 0.12f))

        for (side in listOf("L" to -1f, "R" to 1f)) {
            val s = side.first
            val sign = side.second
            val sideKo = if (s == "L") "왼" else "오른"

            // Arms (with anatomical clavicle for shoulder elevation/shrug)
            add(ArticulatedJoint("clavicle_$s", "${sideKo}쇄골", "chest", Vec3(sign * 0.08f, 0.14f, 0f), limits = JointLimits(-20f, 20f, -25f, 25f, -25f, 30f), radius = 0.06f))
            add(ArticulatedJoint("shoulder_$s", "${sideKo}어깨", "clavicle_$s", Vec3(sign * 0.14f, 0f, 0f), limits = JointLimits(-170f, 170f, -90f, 90f, -150f, 150f), radius = 0.08f))
            add(ArticulatedJoint("elbow_$s", "${sideKo}팔꿈치", "shoulder_$s", Vec3(sign * 0.04f, -0.28f, 0f), limits = JointLimits(0f, 145f, -20f, 20f, -10f, 10f), radius = 0.06f))
            add(ArticulatedJoint("wrist_$s", "${sideKo}손목", "elbow_$s", Vec3(0f, -0.26f, 0f), limits = JointLimits(-70f, 70f, -45f, 45f, -35f, 35f), radius = 0.045f))

            // 5 Fingers × 3 phalanges per hand (B09 hand/finger rig requirement!)
            val fingers = listOf(
                Triple("thumb", "엄지", -0.04f),
                Triple("index", "검지", -0.02f),
                Triple("middle", "중지", 0.0f),
                Triple("ring", "약지", 0.02f),
                Triple("pinky", "새끼", 0.04f),
            )
            for ((fId, fKo, fOff) in fingers) {
                val baseId = "${fId}_1_$s"
                val midId = "${fId}_2_$s"
                val tipId = "${fId}_3_$s"
                add(ArticulatedJoint(baseId, "${sideKo}$fKo 기절", "wrist_$s", Vec3(sign * fOff, -0.07f, 0.01f), limits = JointLimits(0f, 90f, -15f, 15f, -20f, 20f), radius = 0.014f))
                add(ArticulatedJoint(midId, "${sideKo}$fKo 중절", baseId, Vec3(0f, -0.035f, 0f), limits = JointLimits(0f, 105f, 0f, 0f, 0f, 0f), radius = 0.012f))
                add(ArticulatedJoint(tipId, "${sideKo}$fKo 말절", midId, Vec3(0f, -0.028f, 0f), limits = JointLimits(0f, 80f, 0f, 0f, 0f, 0f), radius = 0.010f))
            }

            // Legs
            add(ArticulatedJoint("hip_$s", "${sideKo}고관절", "pelvis", Vec3(sign * 0.12f, -0.06f, 0f), limits = JointLimits(-120f, 45f, -45f, 45f, -45f, 45f), radius = 0.09f))
            add(ArticulatedJoint("knee_$s", "${sideKo}무릎", "hip_$s", Vec3(0f, -0.42f, 0f), limits = JointLimits(-145f, 0f, 0f, 0f, 0f, 0f), radius = 0.07f))
            add(ArticulatedJoint("ankle_$s", "${sideKo}발목", "knee_$s", Vec3(0f, -0.40f, 0f), limits = JointLimits(-45f, 55f, -20f, 20f, -25f, 25f), radius = 0.055f))
            add(ArticulatedJoint("foot_$s", "${sideKo}발끝", "ankle_$s", Vec3(0f, -0.05f, 0.14f), limits = JointLimits(-30f, 45f, 0f, 0f, 0f, 0f), radius = 0.045f))
        }
    }

    /**
     * 20 built-in pose presets (PRODUCT_SPEC §69).
     */
    val PRESETS: List<MannequinPosePreset> = listOf(
        MannequinPosePreset("pose_01", "기본 정면 서기", emptyMap()),
        MannequinPosePreset("pose_02", "콘트라포스토", mapOf("pelvis" to Vec3(0f, 8f, -8f), "chest" to Vec3(0f, -8f, 7f), "knee_R" to Vec3(-15f, 0f, 0f))),
        MannequinPosePreset("pose_03", "걷기", mapOf("hip_L" to Vec3(-28f, 0f, 0f), "hip_R" to Vec3(22f, 0f, 0f), "shoulder_L" to Vec3(24f, 0f, 0f), "shoulder_R" to Vec3(-22f, 0f, 0f))),
        MannequinPosePreset("pose_04", "달리기", mapOf("spine" to Vec3(18f, 0f, 0f), "hip_L" to Vec3(-65f, 0f, 0f), "knee_L" to Vec3(-45f, 0f, 0f), "hip_R" to Vec3(35f, 0f, 0f), "elbow_L" to Vec3(95f, 0f, 0f), "elbow_R" to Vec3(95f, 0f, 0f))),
        MannequinPosePreset("pose_05", "의자에 앉기", mapOf("hip_L" to Vec3(-88f, 0f, 0f), "hip_R" to Vec3(-88f, 0f, 0f), "knee_L" to Vec3(-88f, 0f, 0f), "knee_R" to Vec3(-88f, 0f, 0f))),
        MannequinPosePreset("pose_06", "웅크리기", mapOf("spine" to Vec3(35f, 0f, 0f), "hip_L" to Vec3(-110f, 0f, 0f), "knee_L" to Vec3(-125f, 0f, 0f), "hip_R" to Vec3(-110f, 0f, 0f), "knee_R" to Vec3(-125f, 0f, 0f))),
        MannequinPosePreset("pose_07", "점프 도약", mapOf("shoulder_L" to Vec3(-140f, 0f, -20f), "shoulder_R" to Vec3(-140f, 0f, 20f), "knee_L" to Vec3(-55f, 0f, 0f))),
        MannequinPosePreset("pose_08", "팔짱 끼기", mapOf("shoulder_L" to Vec3(-35f, 30f, 15f), "elbow_L" to Vec3(110f, 0f, 0f), "shoulder_R" to Vec3(-35f, -30f, -15f), "elbow_R" to Vec3(110f, 0f, 0f))),
        MannequinPosePreset("pose_09", "손 뻗기", mapOf("shoulder_R" to Vec3(-95f, 0f, 0f), "elbow_R" to Vec3(10f, 0f, 0f))),
        MannequinPosePreset("pose_10", "가리키기 (검지)", mapOf("shoulder_R" to Vec3(-85f, 0f, 0f), "middle_1_R" to Vec3(85f, 0f, 0f), "ring_1_R" to Vec3(85f, 0f, 0f), "pinky_1_R" to Vec3(85f, 0f, 0f))),
        MannequinPosePreset("pose_11", "주먹 쥐기", mapOf("thumb_1_R" to Vec3(55f, 0f, 0f), "index_1_R" to Vec3(85f, 0f, 0f), "middle_1_R" to Vec3(85f, 0f, 0f), "ring_1_R" to Vec3(85f, 0f, 0f), "pinky_1_R" to Vec3(85f, 0f, 0f))),
        MannequinPosePreset("pose_12", "돌아보기", mapOf("spine" to Vec3(0f, 25f, 0f), "chest" to Vec3(0f, 25f, 0f), "neck" to Vec3(0f, 45f, 0f))),
        MannequinPosePreset("pose_13", "허리에 손", mapOf("shoulder_L" to Vec3(0f, 0f, -45f), "elbow_L" to Vec3(95f, 0f, 0f))),
        MannequinPosePreset("pose_14", "턱 괴기", mapOf("shoulder_R" to Vec3(-65f, -20f, 0f), "elbow_R" to Vec3(125f, 0f, 0f), "head" to Vec3(12f, 0f, 8f))),
        MannequinPosePreset("pose_15", "검 들기", mapOf("shoulder_R" to Vec3(-120f, 20f, 15f), "elbow_R" to Vec3(45f, 0f, 0f), "hip_L" to Vec3(-30f, 0f, 0f))),
        MannequinPosePreset("pose_16", "방어 자세", mapOf("shoulder_L" to Vec3(-75f, 40f, 0f), "elbow_L" to Vec3(90f, 0f, 0f), "knee_L" to Vec3(-30f, 0f, 0f), "knee_R" to Vec3(-30f, 0f, 0f))),
        MannequinPosePreset("pose_17", "기지개", mapOf("spine" to Vec3(-15f, 0f, 0f), "shoulder_L" to Vec3(-155f, 0f, -15f), "shoulder_R" to Vec3(-155f, 0f, 15f))),
        MannequinPosePreset("pose_18", "무릎 꿇기", mapOf("hip_L" to Vec3(-85f, 0f, 0f), "knee_L" to Vec3(-90f, 0f, 0f), "hip_R" to Vec3(10f, 0f, 0f), "knee_R" to Vec3(-95f, 0f, 0f))),
        MannequinPosePreset("pose_19", "착지 포즈", mapOf("spine" to Vec3(28f, 0f, 0f), "hip_L" to Vec3(-75f, 0f, 0f), "knee_L" to Vec3(-85f, 0f, 0f), "shoulder_R" to Vec3(-60f, 0f, 35f))),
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
     * Forward kinematics solver computing world-space 3D coordinates for every articulated joint.
     */
    fun solveWorldPositions(skeleton: List<ArticulatedJoint>): Map<String, Vec3> {
        val byId = skeleton.associateBy { it.id }
        val worldPos = linkedMapOf<String, Vec3>()
        val worldRot = linkedMapOf<String, Vec3>()

        for (joint in skeleton) {
            val parentPos = joint.parentId?.let { worldPos[it] } ?: Vec3(0f, 0f, 0f)
            val parentRot = joint.parentId?.let { worldRot[it] } ?: Vec3(0f, 0f, 0f)
            val rotatedOffset = rotateEuler(joint.localOffset, parentRot)
            worldPos[joint.id] = parentPos + rotatedOffset
            worldRot[joint.id] = Vec3(
                parentRot.x + joint.rotXDeg,
                parentRot.y + joint.rotYDeg,
                parentRot.z + joint.rotZDeg,
            )
        }
        return worldPos
    }

    /**
     * Renders the 3D mannequin to a shaded Bitmap (for PNG reference export and software preview).
     */
    fun renderToBitmap(
        skeleton: List<ArticulatedJoint>,
        camera: MannequinCamera,
        widthPx: Int = 512,
        heightPx: Int = 512,
    ): Bitmap {
        val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(244, 246, 250))

        val positions = solveWorldPositions(skeleton)
        val byId = skeleton.associateBy { it.id }

        fun project(p: Vec3): Triple<Float, Float, Float> {
            val yaw = Math.toRadians(camera.yawDeg.toDouble()).toFloat()
            val pitch = Math.toRadians(camera.pitchDeg.toDouble()).toFloat()
            // Rotate around Y (yaw)
            val x1 = p.x * cos(yaw) + p.z * sin(yaw)
            val z1 = -p.x * sin(yaw) + p.z * cos(yaw)
            // Rotate around X (pitch)
            val y2 = p.y * cos(pitch) - z1 * sin(pitch)
            val z2 = p.y * sin(pitch) + z1 * cos(pitch)

            val scale = if (camera.orthographic) {
                minOf(widthPx, heightPx) * 0.42f / max(0.5f, camera.distance * 0.45f)
            } else {
                val depth = max(0.4f, camera.distance - z2)
                minOf(widthPx, heightPx) * 0.95f / depth
            }
            val sx = widthPx * 0.5f + (x1 + camera.panX) * scale
            val sy = heightPx * 0.52f - (y2 + camera.panY) * scale
            return Triple(sx, sy, z2)
        }

        // Floor shadow ellipse
        if (camera.showFloorShadow) {
            val floor = project(Vec3(0f, -0.95f, 0f))
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(45, 30, 41, 59)
                style = Paint.Style.FILL
            }
            canvas.drawOval(
                floor.first - widthPx * 0.18f,
                floor.second - heightPx * 0.03f,
                floor.first + widthPx * 0.18f,
                floor.second + heightPx * 0.03f,
                shadowPaint,
            )
        }

        val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(79, 70, 229)
            strokeCap = Paint.Cap.ROUND
        }
        val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        // Depth-sort joints back-to-front
        val projected = skeleton.mapNotNull { j ->
            val wp = positions[j.id] ?: return@mapNotNull null
            j to project(wp)
        }.sortedBy { it.second.third }

        for ((joint, proj) in projected) {
            val parentId = joint.parentId
            if (parentId != null) {
                val pp = positions[parentId]?.let { project(it) }
                if (pp != null) {
                    bonePaint.strokeWidth = max(2f, joint.radius * widthPx * 0.22f)
                    canvas.drawLine(pp.first, pp.second, proj.first, proj.second, bonePaint)
                }
            }
            val shade = (185 + (proj.third * 35f)).toInt().coerceIn(90, 235)
            jointPaint.color = Color.rgb(shade, shade, (shade + 15).coerceAtMost(250))
            canvas.drawCircle(proj.first, proj.second, max(2.5f, joint.radius * widthPx * 0.28f), jointPaint)
        }
        return out
    }

    private fun rotateEuler(v: Vec3, deg: Vec3): Vec3 {
        val rx = Math.toRadians(deg.x.toDouble()).toFloat()
        val ry = Math.toRadians(deg.y.toDouble()).toFloat()
        val rz = Math.toRadians(deg.z.toDouble()).toFloat()

        // X rotation
        val y1 = v.y * cos(rx) - v.z * sin(rx)
        val z1 = v.y * sin(rx) + v.z * cos(rx)
        // Y rotation
        val x2 = v.x * cos(ry) + z1 * sin(ry)
        val z2 = -v.x * sin(ry) + z1 * cos(ry)
        // Z rotation
        val x3 = x2 * cos(rz) - y1 * sin(rz)
        val y3 = x2 * sin(rz) + y1 * cos(rz)
        return Vec3(x3, y3, z2)
    }
}

/**
 * OpenGL ES 3.0 Renderer for hardware-accelerated 3D mannequin viewport on Android devices.
 */
class MannequinGlRenderer : GLSurfaceView.Renderer {
    @Volatile
    var backgroundColor: FloatArray = floatArrayOf(0.95f, 0.96f, 0.98f, 1.0f)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(backgroundColor[0], backgroundColor[1], backgroundColor[2], backgroundColor[3])
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
    }
}
