package com.pashkite.artium.feature.practice

import com.pashkite.artium.core.model.ArtiumJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

@Serializable
enum class FigureBase(val labelKo: String, internal val mesh: String) { FEMALE("여성형", "female"), MALE("남성형", "male") }

@Serializable
enum class HairStyle(val labelKo: String, internal val mesh: String?) {
    NONE("없음", null), SHORT("짧은 머리", "hair_short"), BOB("단발", "hair_bob"), LONG("긴 머리", "hair_long"),
    PONYTAIL("포니테일", "hair_ponytail"), TWIN("양갈래", "hair_twin"), BUN("올림머리", "hair_bun")
}

/** Proportions of a figure; 1 = the mannequin as modelled (about 7.8 heads tall). */
@Serializable
data class BodyShape(
    val head: Float = 1f,
    val torso: Float = 1f,
    val legs: Float = 1f,
    val arms: Float = 1f,
    val shoulders: Float = 1f,
    val hips: Float = 1f,
    val bulk: Float = 1f,
    val hands: Float = 1f,
    val feet: Float = 1f,
) {
    /** Scale of the body part that hangs on [joint], along the rest pose's axes. */
    internal fun scaleOf(joint: String): Vec3 = when {
        joint == "head" -> Vec3(head, head, head)
        joint == "neck" -> Vec3(bulk, torso, bulk)
        joint == "chest" -> Vec3(shoulders, torso, bulk)
        joint == "spine" -> Vec3((shoulders + hips) * 0.5f, torso, bulk)
        joint == "pelvis" -> Vec3(hips, torso, bulk)
        joint.startsWith("clavicle") -> Vec3(shoulders, bulk, bulk)
        joint.startsWith("shoulder") || joint.startsWith("elbow") -> Vec3(bulk, arms, bulk)
        joint.startsWith("hip") || joint.startsWith("knee") -> Vec3(bulk, legs, bulk)
        joint.startsWith("ankle") || joint.startsWith("foot") -> Vec3(feet, feet, feet)
        else -> Vec3(hands, hands, hands)
    }
}

enum class BodyPreset(val labelKo: String, val shape: BodyShape) {
    STANDARD("기본", BodyShape()),
    TALL("8등신", BodyShape(head = 0.97f, legs = 1.05f, arms = 1.02f)),
    HERO("근육형", BodyShape(head = 0.98f, legs = 1.03f, shoulders = 1.12f, bulk = 1.16f, hands = 1.06f, feet = 1.06f)),
    SLIM("마른 체형", BodyShape(shoulders = 0.96f, hips = 0.95f, bulk = 0.86f)),
    TEEN("6등신", BodyShape(head = 1.2f, torso = 0.92f, legs = 0.9f, arms = 0.92f, shoulders = 0.9f, bulk = 0.9f)),
    CHILD("어린이", BodyShape(head = 1.3f, torso = 0.8f, legs = 0.74f, arms = 0.78f, shoulders = 0.8f, hips = 0.86f, bulk = 0.84f)),
    CHIBI("SD 3등신", BodyShape(head = 1.62f, torso = 0.56f, legs = 0.42f, arms = 0.52f, shoulders = 0.74f, hips = 0.84f, bulk = 0.86f)),
}

/** One posed person. Joint rotations are degrees, only those that are not zero. */
@Serializable
data class SceneFigure(
    val id: Int,
    val rotations: Map<String, Vec3> = emptyMap(),
    val body: BodyShape = BodyShape(),
    val base: FigureBase = FigureBase.FEMALE,
    val hair: HairStyle = HairStyle.NONE,
    val face: FaceExpression = FaceExpression(),
    val outfit: Outfit = Outfit(),
    val x: Float = 0f,
    val z: Float = 0f,
    /** Height above the floor (a jump); 0 = the lowest point of the pose touches the floor. */
    val lift: Float = 0f,
    val yawDeg: Float = 0f,
    val scale: Float = 1f,
)

@Serializable
enum class PropKind(val labelKo: String) { BOX("상자"), CYLINDER("원기둥"), BALL("공"), MODEL("3D 파일") }

/** A simple object: a seat, a table, a wall, a ball. Sizes are in the figure's units (a person is about 1.9 tall). */
@Serializable
data class SceneProp(
    val id: Int,
    val kind: PropKind,
    val x: Float = 0f,
    val z: Float = 0f,
    val y: Float = 0f,
    val yawDeg: Float = 0f,
    val width: Float = 0.5f,
    val height: Float = 0.5f,
    val depth: Float = 0.5f,
    /** For [PropKind.MODEL]: which of the [SceneModels]. */
    val model: String? = null,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
)

@Serializable
data class SceneCamera(
    val yawDeg: Float = 25f,
    /** Above 0 the camera looks down on the scene, below 0 up at it. */
    val pitchDeg: Float = 8f,
    val rollDeg: Float = 0f,
    val targetX: Float = 0f,
    val targetY: Float = 0.95f,
    val targetZ: Float = 0f,
    /** Height of the picture at the target, in scene units: smaller = closer. */
    val frame: Float = 2.5f,
    /** Field of view. The camera moves so the target keeps its size, so this changes only the perspective. */
    val fovDeg: Float = 30f,
)

@Serializable
enum class SceneStyle(val labelKo: String) { SOLID("입체"), CEL("셀 명암"), LINE("선화") }

@Serializable
data class PoseScene(
    val figures: List<SceneFigure> = listOf(SceneFigure(1, ScenePoses.RELAXED.rotations, hair = HairStyle.BOB)),
    val props: List<SceneProp> = emptyList(),
    val camera: SceneCamera = SceneCamera(),
    val lightAzimuthDeg: Float = 45f,
    val lightElevationDeg: Float = 50f,
    val style: SceneStyle = SceneStyle.SOLID,
    val showGrid: Boolean = true,
    val showShadow: Boolean = true,
    /** Eyes, brows and mouth. */
    val showFace: Boolean = true,
    /** The construction cross on the face. */
    val showFaceGuide: Boolean = true,
) {
    fun encode(): String = ArtiumJson.encodeToString(this)

    fun nextId(): Int = ((figures.map { it.id } + props.map { it.id }).maxOrNull() ?: 0) + 1

    fun figure(id: Int?): SceneFigure? = figures.firstOrNull { it.id == id }
    fun prop(id: Int?): SceneProp? = props.firstOrNull { it.id == id }

    fun withFigure(f: SceneFigure) = copy(figures = figures.map { if (it.id == f.id) f else it })
    fun withProp(p: SceneProp) = copy(props = props.map { if (it.id == p.id) p else it })

    /** Every figure and prop inside the picture: what a new or rearranged scene should show. */
    fun framed(): PoseScene {
        val xs = figures.map { it.x } + props.map { it.x }
        val zs = figures.map { it.z } + props.map { it.z }
        if (xs.isEmpty()) return this
        val tall = figures.maxOfOrNull { PoseSceneEngine.standingHeight(it) + it.lift } ?: props.maxOf { it.y + it.height }
        val spread = max(xs.max() - xs.min(), zs.max() - zs.min()) + 1.1f
        return copy(camera = camera.copy(targetX = (xs.max() + xs.min()) / 2, targetZ = (zs.max() + zs.min()) / 2, targetY = tall * 0.5f, frame = max(tall * 1.25f, spread)))
    }

    companion object {
        const val MAX_FIGURES = 4
        const val MAX_PROPS = 8

        fun decode(json: String): PoseScene = ArtiumJson.decodeFromString(serializer(), json)
    }
}

/** A scene saved inside an artwork, with the layer it was last put on. */
@Serializable
data class StoredPoseScene(val scene: PoseScene, val layerId: String) {
    fun encode(): String = ArtiumJson.encodeToString(this)

    companion object {
        const val ENTRY = "pose3d.json"

        fun decode(json: String): StoredPoseScene = ArtiumJson.decodeFromString(serializer(), json)
    }
}

/** Camera angles and shot sizes used in comics and film, to try a composition quickly. */
enum class SceneAngle(val labelKo: String, val yawDeg: Float, val pitchDeg: Float, val rollDeg: Float = 0f) {
    FRONT("정면", 0f, 3f),
    THREE_QUARTER("3/4", 35f, 6f),
    SIDE("옆", 90f, 4f),
    BACK("뒤", 180f, 6f),
    HIGH("부감", 25f, 38f),
    LOW("앙각", 25f, -24f),
    TOP("바로 위", 0f, 84f),
    DUTCH("기울임", 25f, 4f, 14f),
}

enum class SceneShot(val labelKo: String, val frame: Float, val centre: Float) {
    /** [frame] and [centre] are fractions of the figure's standing height. */
    FULL("전신", 1.25f, 0.5f),
    KNEE("무릎 위", 0.85f, 0.66f),
    WAIST("허리 위", 0.58f, 0.78f),
    FACE("얼굴", 0.3f, 0.92f),
    WIDE("멀리", 2.4f, 0.55f),
}

enum class HandPose(val labelKo: String, private val curl: List<Triple<Float, Float, Float>>) {
    /** Base, middle and tip bend of thumb, index, middle, ring and little finger. */
    RELAXED("자연스럽게", listOf(Triple(12f, 10f, 5f), Triple(16f, 22f, 10f), Triple(22f, 26f, 12f), Triple(26f, 30f, 14f), Triple(30f, 32f, 16f))),
    OPEN("펴기", List(5) { Triple(0f, 0f, 0f) }),
    FIST("주먹", listOf(Triple(45f, 50f, 30f), Triple(85f, 95f, 55f), Triple(85f, 95f, 55f), Triple(85f, 95f, 55f), Triple(85f, 95f, 55f))),
    POINT("가리키기", listOf(Triple(45f, 45f, 25f), Triple(0f, 0f, 0f), Triple(85f, 95f, 55f), Triple(85f, 95f, 55f), Triple(85f, 95f, 55f))),
    PEACE("브이", listOf(Triple(48f, 50f, 30f), Triple(0f, 0f, 0f), Triple(0f, 0f, 0f), Triple(85f, 95f, 55f), Triple(85f, 95f, 55f))),
    GRIP("쥐기", listOf(Triple(35f, 30f, 15f), Triple(55f, 60f, 30f), Triple(55f, 60f, 30f), Triple(55f, 60f, 30f), Triple(55f, 60f, 30f)));

    fun rotations(side: String): Map<String, Vec3> = buildMap {
        FINGERS.forEachIndexed { i, f ->
            put("${f}_1_$side", Vec3(curl[i].first, 0f, if (this@HandPose == PEACE && i == 1) (if (side == "L") -10f else 10f) * -1f else 0f))
            put("${f}_2_$side", Vec3(curl[i].second, 0f, 0f))
            put("${f}_3_$side", Vec3(curl[i].third, 0f, 0f))
        }
    }

    companion object {
        internal val FINGERS = listOf("thumb", "index", "middle", "ring", "pinky")
    }
}

/** World position and rotation of every joint of one figure, and its body vertices, in scene coordinates. */
internal class PosedFigure(
    val joints: Map<String, JointPose>,
    val vertices: FloatArray,
    val normals: FloatArray,
)

/** Posing: forward kinematics with body proportions, standing on the floor, and dragging joints (IK). */
object PoseSceneEngine {
    private val skeleton = Mannequin3DEngine.createDefaultSkeleton()
    private val byId = skeleton.associateBy { it.id }

    /** Joints shown as handles on the selected figure, most useful first where they overlap. */
    val HANDLES: List<String> = listOf(
        "wrist_L", "wrist_R", "ankle_L", "ankle_R", "elbow_L", "elbow_R", "knee_L", "knee_R", "head", "chest", "pelvis",
    )

    fun joint(id: String): ArticulatedJoint? = byId[id]

    fun rotationsOf(pose: List<ArticulatedJoint>): Map<String, Vec3> =
        pose.filter { it.rotXDeg != 0f || it.rotYDeg != 0f || it.rotZDeg != 0f }.associate { it.id to Vec3(it.rotXDeg, it.rotYDeg, it.rotZDeg) }

    /** The figure's pose as the 3D practice screen and its saved poses store it. */
    fun skeletonOf(f: SceneFigure): List<ArticulatedJoint> = skeleton.map { j ->
        f.rotations[j.id]?.let { j.withClampedRotation(it.x, it.y, it.z) } ?: j
    }

    fun setRotation(f: SceneFigure, joint: String, r: Vec3): SceneFigure {
        val j = byId[joint]?.withClampedRotation(r.x, r.y, r.z) ?: return f
        return f.copy(rotations = f.rotations + (joint to Vec3(j.rotXDeg, j.rotYDeg, j.rotZDeg)))
    }

    /** Left and right swapped. */
    fun mirrored(f: SceneFigure): SceneFigure = f.copy(
        rotations = f.rotations.entries.associate { (id, r) ->
            val other = when {
                id.endsWith("_L") -> id.dropLast(1) + "R"
                id.endsWith("_R") -> id.dropLast(1) + "L"
                else -> id
            }
            other to Vec3(r.x, -r.y, -r.z)
        },
        face = f.face.mirrored(),
    )

    // ---- forward kinematics ----

    /** Where each joint sits on its parent, for one of the two figures. */
    private val offsets: Map<FigureBase, Map<String, Vec3>> by lazy {
        FigureBase.entries.associateWith { base ->
            val mesh = checkNotNull(SkinnedMesh.load(base.mesh)) { "mannequin mesh is missing" }
            val rest = mesh.boneNames.zip(mesh.restPositions).toMap()
            skeleton.associate { j -> j.id to (j.parentId?.let { rest.getValue(j.id) - rest.getValue(it) } ?: Vec3(0f, 0f, 0f)) }
        }
    }

    /** Joints in the figure's own space: pelvis at the origin, not yet standing on the floor. */
    internal fun local(rotations: Map<String, Vec3>, body: BodyShape, base: FigureBase): Map<String, JointPose> {
        val offset = offsets.getValue(base)
        val out = LinkedHashMap<String, JointPose>(skeleton.size * 2)
        for (j in skeleton) {
            val r = rotations[j.id]
            val own = if (r == null) Mat3.I else Mat3.euler(r.x, r.y, r.z)
            val parent = j.parentId?.let { out.getValue(it) }
            out[j.id] = if (parent == null) {
                JointPose(Vec3(0f, 0f, 0f), own)
            } else {
                val s = body.scaleOf(j.parentId)
                val o = offset.getValue(j.id)
                JointPose(parent.position + parent.rotation * Vec3(o.x * s.x, o.y * s.y, o.z * s.z), parent.rotation * own)
            }
        }
        return out
    }

    /**
     * The mesh for [base] with these proportions. Figures with young or stylised proportions (fewer than
     * [ADULT_HEADS] heads tall) always get the plain body, whatever was chosen; it has the female joints.
     */
    internal fun meshOf(base: FigureBase, body: BodyShape): String =
        if (base == FigureBase.FEMALE && headsTall(body, base) < ADULT_HEADS) "plain" else base.mesh

    private const val ADULT_HEADS = 7f

    private class Skin(val joints: Map<String, JointPose>, val vertices: FloatArray, val normals: FloatArray, val low: Float, val high: Float) {
        val clothes = LinkedHashMap<SkinnedMesh, Shape>()
        val hair = HashMap<Pair<HairStyle, Float>, Shape>()
    }

    private class Shape(val vertices: FloatArray, val normals: FloatArray)

    /** Skinning is the slow part and does not depend on where the figure stands or on the camera. */
    private val cache = object : LinkedHashMap<Triple<Map<String, Vec3>, BodyShape, FigureBase>, Skin>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Triple<Map<String, Vec3>, BodyShape, FigureBase>, Skin>?) = size > 8
    }

    private fun skin(rotations: Map<String, Vec3>, body: BodyShape, base: FigureBase): Skin {
        val key = Triple(rotations, body, base)
        synchronized(cache) { cache[key]?.let { return it } }
        val joints = local(rotations, body, base)
        val mesh = checkNotNull(SkinnedMesh.load(meshOf(base, body))) { "mannequin mesh is missing" }
        val shape = deform(mesh, joints, body)
        var low = Float.POSITIVE_INFINITY
        var high = Float.NEGATIVE_INFINITY
        for (i in 1 until shape.vertices.size step 3) {
            low = min(low, shape.vertices[i])
            high = max(high, shape.vertices[i])
        }
        return Skin(joints, shape.vertices, shape.normals, low, high).also { synchronized(cache) { cache[key] = it } }
    }

    private fun deform(mesh: SkinnedMesh, joints: Map<String, JointPose>, body: BodyShape): Shape {
        val nb = mesh.boneNames.size
        // Per bone: rotation * scale (positions), rotation / scale (normals), and the translation.
        val m = FloatArray(nb * 9)
        val nm = FloatArray(nb * 9)
        val t = FloatArray(nb * 3)
        for (b in 0 until nb) {
            val name = mesh.boneNames[b]
            val pose = joints.getValue(name)
            val s = body.scaleOf(name)
            val sc = floatArrayOf(s.x, s.y, s.z)
            for (r in 0 until 3) for (c in 0 until 3) {
                m[b * 9 + r * 3 + c] = pose.rotation.m[r * 3 + c] * sc[c]
                nm[b * 9 + r * 3 + c] = pose.rotation.m[r * 3 + c] / sc[c]
            }
            val rest = mesh.restPositions[b]
            val p = pose.position
            t[b * 3] = p.x - (m[b * 9] * rest.x + m[b * 9 + 1] * rest.y + m[b * 9 + 2] * rest.z)
            t[b * 3 + 1] = p.y - (m[b * 9 + 3] * rest.x + m[b * 9 + 4] * rest.y + m[b * 9 + 5] * rest.z)
            t[b * 3 + 2] = p.z - (m[b * 9 + 6] * rest.x + m[b * 9 + 7] * rest.y + m[b * 9 + 8] * rest.z)
        }
        val nv = mesh.vertexCount
        val v = FloatArray(nv * 3)
        val n = FloatArray(nv * 3)
        for (i in 0 until nv) {
            val x = mesh.positions[i * 3]; val y = mesh.positions[i * 3 + 1]; val z = mesh.positions[i * 3 + 2]
            val a = mesh.normals[i * 3]; val c = mesh.normals[i * 3 + 1]; val d = mesh.normals[i * 3 + 2]
            var px = 0f; var py = 0f; var pz = 0f; var nx = 0f; var ny = 0f; var nz = 0f
            for (k in 0 until 4) {
                val w = (mesh.boneWeights[i * 4 + k].toInt() and 0xFF) / 255f
                if (w == 0f) continue
                val b = mesh.boneIndices[i * 4 + k].toInt() and 0xFF
                val o = b * 9
                px += w * (m[o] * x + m[o + 1] * y + m[o + 2] * z + t[b * 3])
                py += w * (m[o + 3] * x + m[o + 4] * y + m[o + 5] * z + t[b * 3 + 1])
                pz += w * (m[o + 6] * x + m[o + 7] * y + m[o + 8] * z + t[b * 3 + 2])
                nx += w * (nm[o] * a + nm[o + 1] * c + nm[o + 2] * d)
                ny += w * (nm[o + 3] * a + nm[o + 4] * c + nm[o + 5] * d)
                nz += w * (nm[o + 6] * a + nm[o + 7] * c + nm[o + 8] * d)
            }
            mesh.slack?.let { loose ->
                val a1 = loose[i * 3]; val c1 = loose[i * 3 + 1]; val d1 = loose[i * 3 + 2]
                var lx = 0f; var ly = 0f; var lz = 0f
                for (k in 0 until 4) {
                    val w = (mesh.boneWeights[i * 4 + k].toInt() and 0xFF) / 255f
                    val o = (mesh.boneIndices[i * 4 + k].toInt() and 0xFF) * 9
                    lx += w * (m[o] * a1 + m[o + 1] * c1 + m[o + 2] * d1)
                    ly += w * (m[o + 3] * a1 + m[o + 4] * c1 + m[o + 5] * d1)
                    lz += w * (m[o + 6] * a1 + m[o + 7] * c1 + m[o + 8] * d1)
                }
                val up = ly / max(1e-6f, kotlin.math.sqrt(lx * lx + ly * ly + lz * lz))
                // Cloth on top of a raised thigh lies on it; under it, it is mostly sat on.
                val sink = if (up > 0f) min(1f, up * 1.6f) else min(0.6f, -up)
                px -= lx * sink; py -= ly * sink; pz -= lz * sink
            }
            val l = 1f / max(1e-6f, kotlin.math.sqrt(nx * nx + ny * ny + nz * nz))
            v[i * 3] = px; v[i * 3 + 1] = py; v[i * 3 + 2] = pz
            n[i * 3] = nx * l; n[i * 3 + 1] = ny * l; n[i * 3 + 2] = nz * l
        }
        return Shape(v, n)
    }

    internal fun pose(f: SceneFigure): PosedFigure {
        val s = skin(f.rotations, f.body, f.base)
        return place(f, s, s.vertices, s.normals)
    }

    /** A garment on the figure, in its present pose. */
    internal fun wear(f: SceneFigure, garment: SkinnedMesh): PosedFigure {
        val s = skin(f.rotations, f.body, f.base)
        val shape = synchronized(s.clothes) {
            s.clothes[garment] ?: deform(garment, s.joints, f.body).also {
                if (s.clothes.size >= 12) s.clothes.remove(s.clothes.keys.first())
                s.clothes[garment] = it
            }
        }
        return place(f, s, shape.vertices, shape.normals)
    }

    /** The hair on the figure's head: long hair hangs down and lies on the shoulders and back, short hair goes with the head. */
    internal fun hair(f: SceneFigure, mesh: SkinnedMesh): PosedFigure {
        val rig = HairRig.of(f.hair) ?: return PosedFigure(emptyMap(), onHead(f, mesh, mesh.positions), onHead(f, mesh, mesh.normals, directions = true))
        val s = skin(f.rotations, f.body, f.base)
        val cloth = f.outfit.thicknessAtShoulders
        val shape = synchronized(s.hair) {
            s.hair.getOrPut(f.hair to cloth) {
                val parts = checkNotNull(SkinnedMesh.load(meshOf(f.base, f.body))).parts
                rig.hang(s.joints.getValue("head"), f.body.head, s.vertices, s.normals, parts, cloth).let { (v, n) -> Shape(v, n) }
            }
        }
        return place(f, s, shape.vertices, shape.normals)
    }

    private fun place(f: SceneFigure, s: Skin, vertices: FloatArray, normals: FloatArray): PosedFigure {
        val turn = Mat3.rotY(f.yawDeg)
        val dy = f.lift - s.low * f.scale
        val c = turn.m[0]; val sn = turn.m[2]
        val v = FloatArray(vertices.size)
        val n = FloatArray(vertices.size)
        var i = 0
        while (i < v.size) {
            val x = vertices[i]; val z = vertices[i + 2]
            v[i] = (c * x + sn * z) * f.scale + f.x
            v[i + 1] = vertices[i + 1] * f.scale + dy
            v[i + 2] = (-sn * x + c * z) * f.scale + f.z
            val a = normals[i]; val b = normals[i + 2]
            n[i] = c * a + sn * b
            n[i + 1] = normals[i + 1]
            n[i + 2] = -sn * a + c * b
            i += 3
        }
        return PosedFigure(jointsOf(f), v, n)
    }

    private fun jointsOf(f: SceneFigure): Map<String, JointPose> {
        val s = skin(f.rotations, f.body, f.base)
        val turn = Mat3.rotY(f.yawDeg)
        val origin = Vec3(f.x, f.lift - s.low * f.scale, f.z)
        return s.joints.mapValues { (_, p) -> JointPose(origin + turn * (p.position * f.scale), turn * p.rotation) }
    }

    /** Moves rest-pose points that belong to the head (hair, face lines) to where the head is now. */
    internal fun onHead(f: SceneFigure, mesh: SkinnedMesh, points: FloatArray, directions: Boolean = false): FloatArray {
        val pose = jointsOf(f).getValue("head")
        val rest = mesh.restPositions[mesh.boneNames.indexOf("head")]
        val k = f.body.head * f.scale
        val m = pose.rotation.m
        val out = FloatArray(points.size)
        var i = 0
        while (i < points.size) {
            val x = if (directions) points[i] else (points[i] - rest.x) * k
            val y = if (directions) points[i + 1] else (points[i + 1] - rest.y) * k
            val z = if (directions) points[i + 2] else (points[i + 2] - rest.z) * k
            out[i] = m[0] * x + m[1] * y + m[2] * z + if (directions) 0f else pose.position.x
            out[i + 1] = m[3] * x + m[4] * y + m[5] * z + if (directions) 0f else pose.position.y
            out[i + 2] = m[6] * x + m[7] * y + m[8] * z + if (directions) 0f else pose.position.z
            i += 3
        }
        return out
    }

    /** Joint centres in the scene. */
    fun jointPositions(f: SceneFigure): Map<String, Vec3> = jointsOf(f).mapValues { it.value.position }

    /** From the head joint to just above the crown: the head's handle sits there, clear of the face. */
    fun crown(f: SceneFigure): Vec3 = jointsOf(f).getValue("head").rotation * Vec3(0f, 0.235f * f.body.head * f.scale, 0f)

    /** Height when standing straight. */
    fun standingHeight(f: SceneFigure): Float = skin(emptyMap(), f.body, f.base).let { (it.high - it.low) * f.scale }

    /** How many heads tall the figure is (등신), from the joints: sole, jaw and crown sit at fixed distances from them. */
    fun headsTall(body: BodyShape, base: FigureBase = FigureBase.FEMALE): Float {
        val joints = local(emptyMap(), body, base)
        val head = joints.getValue("head").position.y
        val sole = joints.getValue("ankle_L").position.y - 0.068f * body.feet
        return (head + 0.198f * body.head - sole) / (0.264f * body.head)
    }

    // ---- dragging ----

    /** Joints that move when [joint] is dragged, with how willingly each turns about x, y and z. */
    private fun chain(joint: String): List<Pair<String, Vec3>> {
        val s = joint.takeLast(1)
        return when (joint.substringBefore('_')) {
            "wrist" -> listOf("shoulder_$s" to Vec3(1f, 0.5f, 1f), "elbow_$s" to Vec3(1f, 0f, 0f))
            "elbow" -> listOf("clavicle_$s" to Vec3(0f, 0.2f, 0.2f), "shoulder_$s" to Vec3(1f, 0f, 1f))
            "ankle" -> listOf("hip_$s" to Vec3(1f, 0.35f, 1f), "knee_$s" to Vec3(1f, 0f, 0f))
            "knee" -> listOf("hip_$s" to Vec3(1f, 0f, 1f))
            "head" -> listOf("spine" to Vec3(0.4f, 0f, 0.4f), "chest" to Vec3(0.5f, 0f, 0.5f), "neck" to Vec3(1f, 0f, 1f))
            "chest" -> listOf("pelvis" to Vec3(0.3f, 0f, 0.3f), "spine" to Vec3(1f, 0f, 1f))
            else -> emptyList()
        }
    }

    /** When the arm alone cannot reach, the shoulder girdle and the back lean after it. */
    private fun reach(joint: String): List<Pair<String, Vec3>> = when (joint.substringBefore('_')) {
        "wrist" -> listOf("spine" to Vec3(0.35f, 0.25f, 0.35f), "chest" to Vec3(0.35f, 0.3f, 0.35f), "clavicle_${joint.takeLast(1)}" to Vec3(0f, 0.5f, 0.5f))
        else -> emptyList()
    }

    /**
     * Moves [joint] towards [target] (scene coordinates) as a person would: the limb bends within its
     * limits, a foot keeps its angle to the floor, and dragging the hips leaves both feet where they are.
     */
    fun drag(f: SceneFigure, joint: String, target: Vec3): SceneFigure {
        val now = jointsOf(f)
        val here = now[joint]?.position ?: return f
        if (joint == "pelvis") return dragHips(f, target - here)
        val inverse = Mat3.rotY(-f.yawDeg)
        val own = local(f.rotations, f.body, f.base)
        val goal = own.getValue(joint).position + (inverse * (target - here)) * (1f / f.scale)
        var rot = solve(f.rotations, f, joint, goal, chain(joint))
        val extra = reach(joint)
        if (extra.isNotEmpty() && (local(rot, f.body, f.base).getValue(joint).position - goal).len() > 0.03f) {
            rot = solve(rot, f, joint, goal, extra + chain(joint))
        }
        if (joint.startsWith("ankle")) rot = keepFoot(rot, f, joint, own.getValue(joint).rotation)
        return f.copy(rotations = rot)
    }

    private fun dragHips(f: SceneFigure, move: Vec3): SceneFigure {
        val step = (Mat3.rotY(-f.yawDeg) * move) * (1f / f.scale)
        val before = local(f.rotations, f.body, f.base)
        var rot = f.rotations
        for (s in listOf("L", "R")) {
            val ankle = before.getValue("ankle_$s")
            rot = solve(rot, f, "ankle_$s", ankle.position - step, chain("ankle_$s"))
            rot = keepFoot(rot, f, "ankle_$s", ankle.rotation)
        }
        return f.copy(rotations = rot, x = f.x + move.x, z = f.z + move.z)
    }

    private fun keepFoot(rot: Map<String, Vec3>, f: SceneFigure, ankle: String, wanted: Mat3): Map<String, Vec3> {
        val knee = local(rot, f.body, f.base).getValue("knee_${ankle.takeLast(1)}").rotation
        val e = toEuler(transpose(knee) * wanted)
        val j = byId.getValue(ankle).withClampedRotation(e.x, e.y, e.z)
        return rot + (ankle to Vec3(j.rotXDeg, j.rotYDeg, j.rotZDeg))
    }

    private fun transpose(a: Mat3) = Mat3(floatArrayOf(a.m[0], a.m[3], a.m[6], a.m[1], a.m[4], a.m[7], a.m[2], a.m[5], a.m[8]))

    /** Inverse of [Mat3.euler]: degrees for Z * Y * X. */
    internal fun toEuler(r: Mat3): Vec3 {
        val m = r.m
        val y = asin((-m[6]).coerceIn(-1f, 1f))
        val x = atan2(m[7], m[8])
        val z = atan2(m[3], m[0])
        fun deg(a: Float) = Math.toDegrees(a.toDouble()).toFloat()
        return Vec3(deg(x), deg(y), deg(z))
    }

    /** Damped least squares over the free axes of [joints]; every step stays inside the joint limits. */
    private fun solve(
        start: Map<String, Vec3>,
        f: SceneFigure,
        end: String,
        goal: Vec3,
        joints: List<Pair<String, Vec3>>,
    ): Map<String, Vec3> {
        val rot = HashMap(start)
        // A straight knee or elbow cannot start to bend by itself: every small turn moves the end sideways.
        val hinge = joints.lastOrNull()?.first?.takeIf { it.startsWith("elbow") || it.startsWith("knee") }
        if (hinge != null) {
            val pose = local(rot, f.body, f.base)
            val root = pose.getValue(joints[joints.lastIndex - 1].first).position
            val r = rot[hinge] ?: Vec3(0f, 0f, 0f)
            if (abs(r.x) < 6f && (goal - root).len() < (pose.getValue(end).position - root).len() * 0.995f) {
                rot[hinge] = Vec3(if (hinge.startsWith("elbow")) -12f else 12f, r.y, r.z)
            }
        }
        repeat(24) {
            val pose = local(rot, f.body, f.base)
            val tip = pose.getValue(end).position
            var error = goal - tip
            val far = error.len()
            if (far < 0.002f) return rot
            if (far > 0.12f) error = error * (0.12f / far)
            // Columns: how the tip moves per radian about each free axis.
            val axes = ArrayList<Triple<String, Int, Vec3>>()
            for ((id, will) in joints) {
                val j = byId.getValue(id)
                val parent = j.parentId?.let { pose.getValue(it).rotation } ?: Mat3.I
                val r = rot[id] ?: Vec3(0f, 0f, 0f)
                val arm = tip - pose.getValue(id).position
                val z = parent * Vec3(0f, 0f, 1f)
                val y = parent * (Mat3.rotZ(r.z) * Vec3(0f, 1f, 0f))
                val x = parent * (Mat3.rotZ(r.z) * (Mat3.rotY(r.y) * Vec3(1f, 0f, 0f)))
                if (will.x > 0f) axes += Triple(id, 0, x.cross(arm) * will.x)
                if (will.y > 0f) axes += Triple(id, 1, y.cross(arm) * will.y)
                if (will.z > 0f) axes += Triple(id, 2, z.cross(arm) * will.z)
            }
            val will = joints.toMap()
            val a = FloatArray(9)
            for ((_, _, c) in axes) {
                a[0] += c.x * c.x; a[1] += c.x * c.y; a[2] += c.x * c.z
                a[4] += c.y * c.y; a[5] += c.y * c.z; a[8] += c.z * c.z
            }
            val damp = 0.0025f
            a[0] += damp; a[4] += damp; a[8] += damp
            a[3] = a[1]; a[6] = a[2]; a[7] = a[5]
            val w = solve3(a, error)
            for ((id, axis, c) in axes) {
                val weight = will.getValue(id).let { if (axis == 0) it.x else if (axis == 1) it.y else it.z }
                val d = Math.toDegrees((c.dot(w) * weight).toDouble()).toFloat().coerceIn(-25f, 25f)
                val r = rot[id] ?: Vec3(0f, 0f, 0f)
                val next = byId.getValue(id).withClampedRotation(
                    if (axis == 0) r.x + d else r.x,
                    if (axis == 1) r.y + d else r.y,
                    if (axis == 2) r.z + d else r.z,
                )
                rot[id] = Vec3(next.rotXDeg, next.rotYDeg, next.rotZDeg)
            }
        }
        return rot
    }

    private fun solve3(a: FloatArray, b: Vec3): Vec3 {
        val c0 = Vec3(a[0], a[3], a[6]); val c1 = Vec3(a[1], a[4], a[7]); val c2 = Vec3(a[2], a[5], a[8])
        val det = c0.dot(c1.cross(c2))
        if (abs(det) < 1e-12f) return Vec3(0f, 0f, 0f)
        return Vec3(b.dot(c1.cross(c2)) / det, c0.dot(b.cross(c2)) / det, c0.dot(c1.cross(b)) / det)
    }
}

/** Projection of the scene onto a [width] x [height] picture. */
class SceneProjector(val camera: SceneCamera, val width: Float, val height: Float) {
    private val view = Mat3.rotZ(camera.rollDeg) * Mat3.rotX(camera.pitchDeg) * Mat3.rotY(-camera.yawDeg)
    private val half = tan(Math.toRadians(camera.fovDeg.toDouble() / 2)).toFloat()
    private val unit = minOf(width, height) * 0.5f / half
    val distance: Float = camera.frame * 0.5f / half
    private val m = view.m

    /** Screen size of one unit at distance 1. */
    internal val pixelsPerUnit: Float get() = unit

    /** Writes screen x, y and the distance in front of the camera (not visible if below [NEAR]) to [out] at [at]. */
    internal fun project(x: Float, y: Float, z: Float, out: FloatArray, at: Int) {
        val dx = x - camera.targetX; val dy = y - camera.targetY; val dz = z - camera.targetZ
        val vx = m[0] * dx + m[1] * dy + m[2] * dz
        val vy = m[3] * dx + m[4] * dy + m[5] * dz
        val d = distance - (m[6] * dx + m[7] * dy + m[8] * dz)
        val s = unit / max(NEAR, d)
        out[at] = width * 0.5f + vx * s
        out[at + 1] = height * 0.5f - vy * s
        out[at + 2] = d
    }

    /** Screen x, y and distance from the camera. */
    fun project(p: Vec3): Vec3 {
        val o = FloatArray(3)
        project(p.x, p.y, p.z, o, 0)
        return Vec3(o[0], o[1], o[2])
    }

    /** The scene point seen at ([sx], [sy]) at [depth] from the camera. */
    fun unproject(sx: Float, sy: Float, depth: Float): Vec3 {
        val s = depth / unit
        return toWorld(Vec3((sx - width * 0.5f) * s, -(sy - height * 0.5f) * s, distance - depth))
    }

    /** Where the view ray through ([sx], [sy]) meets the horizontal plane at height [y]; null if it does not, or far away. */
    fun onPlane(sx: Float, sy: Float, y: Float): Vec3? {
        val eye = toWorld(Vec3(0f, 0f, distance))
        val dir = unproject(sx, sy, 1f) - eye
        if (abs(dir.y) < 1e-4f) return null
        val t = (y - eye.y) / dir.y
        if (t <= 0f || t > 60f) return null
        return eye + dir * t
    }

    /** Two points of the horizon across the picture; null when looking straight up or down. */
    internal fun horizon(): FloatArray? {
        if (abs(camera.pitchDeg) > 80f) return null
        val y = -unit * tan(Math.toRadians(camera.pitchDeg.toDouble())).toFloat()
        val r = Math.toRadians(camera.rollDeg.toDouble())
        val c = kotlin.math.cos(r).toFloat(); val s = kotlin.math.sin(r).toFloat()
        val reach = width + height
        fun point(x: Float): FloatArray = floatArrayOf(width * 0.5f + c * x + s * y, height * 0.5f - s * x + c * y)
        return point(-reach) + point(reach)
    }

    private fun toWorld(v: Vec3) = Vec3(
        m[0] * v.x + m[3] * v.y + m[6] * v.z + camera.targetX,
        m[1] * v.x + m[4] * v.y + m[7] * v.z + camera.targetY,
        m[2] * v.x + m[5] * v.y + m[8] * v.z + camera.targetZ,
    )

    companion object {
        const val NEAR = 0.08f
    }
}
