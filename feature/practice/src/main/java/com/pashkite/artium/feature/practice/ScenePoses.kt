package com.pashkite.artium.feature.practice

/**
 * Poses offered in the 3D composition (ADR-0030). Written for drawing: weight on one leg, shoulders against
 * hips, hands that are not stiff. "L" and "R" are the viewer's sides, as everywhere in the skeleton.
 */
enum class ScenePoses(val labelKo: String, val rotations: Map<String, Vec3>) {
    RELAXED("편하게 서기", arms(l = Arm(4f, -14f, -4f, -14f), r = Arm(2f, 14f, 5f, -18f)) + hands() + mapOf(
        "pelvis" to v(0f, 0f, -4f), "spine" to v(-2f, 0f, 5f), "chest" to v(3f, 0f, 3f), "neck" to v(4f, 0f, -2f), "head" to v(-2f, 6f, 0f),
        "hip_L" to v(-3f, -6f, 2f), "hip_R" to v(-12f, 10f, 9f), "knee_R" to v(18f, 0f, 0f), "ankle_R" to v(-6f, 8f, -3f), "ankle_L" to v(3f, -6f, 2f),
    )),
    HAND_ON_HIP("허리에 손", hands() + mapOf(
        "spine" to v(-3f, -3f, 8f), "chest" to v(2f, -4f, 7f), "pelvis" to v(0f, 4f, -8f), "neck" to v(2f, 0f, -4f), "head" to v(0f, 10f, -6f), "hip_L" to v(-2f, -6f, 5f), "hip_R" to v(-16f, 14f, 14f), "knee_R" to v(24f, 0f, 0f), "ankle_R" to v(-8f, 10f, -4f), "ankle_L" to v(2f, -8f, 3f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_R" to v(0f, 13f, 13f), "elbow_L" to v(-14f, -18f, 0f), "elbow_R" to v(-77f, 0f, 0f), "shoulder_L" to v(4f, -14f, -4f), "shoulder_R" to v(56f, -68f, -40f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(10f, 0f, 30f),
    )),
    WALK("걷기", arms(l = Arm(-24f, -14f, -4f, -22f), r = Arm(22f, 14f, 5f, -12f)) + hands() + mapOf(
        "pelvis" to v(2f, -6f, 2f), "spine" to v(3f, 5f, -2f), "chest" to v(0f, 8f, -1f), "head" to v(-3f, -4f, 0f),
        "hip_L" to v(18f, 0f, 0f), "knee_L" to v(26f, 0f, 0f), "ankle_L" to v(20f, 0f, 0f), "foot_L" to v(-20f, 0f, 0f), "hip_R" to v(-26f, 0f, 0f), "knee_R" to v(6f, 0f, 0f), "ankle_R" to v(-10f, 0f, 0f),
    )),
    RUN("달리기", arms(l = Arm(-52f, -10f, -8f, -92f), r = Arm(52f, 10f, 10f, -86f)) + hands(HandPose.GRIP) + mapOf(
        "pelvis" to v(14f, -10f, 0f), "spine" to v(8f, 8f, 0f), "chest" to v(4f, 14f, 0f), "neck" to v(-10f, -6f, 0f), "head" to v(-10f, -6f, 0f),
        "hip_L" to v(26f, 0f, 0f), "knee_L" to v(66f, 0f, 0f), "ankle_L" to v(30f, 0f, 0f), "hip_R" to v(-74f, 0f, 0f), "knee_R" to v(72f, 0f, 0f), "ankle_R" to v(-4f, 0f, 0f),
    )),
    JUMP("뛰어오르기", hands(HandPose.OPEN) + mapOf(
        "spine" to v(-14f, 0f, 0f), "chest" to v(-10f, 0f, 0f), "pelvis" to v(-8f, 0f, 0f), "head" to v(-14f, 0f, 0f), "hip_L" to v(18f, 0f, -8f), "knee_L" to v(76f, 0f, 0f), "ankle_L" to v(38f, 0f, 0f), "hip_R" to v(-34f, 6f, 10f), "knee_R" to v(74f, 0f, 0f), "ankle_R" to v(36f, 0f, 0f),
        // Hands placed by dragging them (IK), then fixed.
        "elbow_L" to v(-56f, -18f, 0f), "elbow_R" to v(-50f, 18f, 0f), "shoulder_L" to v(-112f, -13f, 7f), "shoulder_R" to v(-116f, 14f, -3f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    SIT("의자에 앉기", hands() + mapOf(
        "spine" to v(32f, 0f, 1f), "chest" to v(16f, 0f, 1f), "pelvis" to v(-6f, 0f, 0f), "neck" to v(-6f, 0f, 0f), "head" to v(-6f, 10f, 0f), "hip_L" to v(-86f, 0f, 3f), "hip_R" to v(-86f, 0f, -3f), "knee_L" to v(82f, 0f, 0f), "knee_R" to v(94f, 0f, 0f), "ankle_R" to v(12f, 0f, 0f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, 1f, 0f), "clavicle_R" to v(0f, -1f, 1f), "elbow_L" to v(-5f, -18f, 0f), "elbow_R" to v(-5f, 18f, 0f), "shoulder_L" to v(-43f, -19f, 25f), "shoulder_R" to v(-52f, 21f, -47f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    CROSS_LEGS("다리 꼬고 앉기", hands() + mapOf(
        "spine" to v(24f, 3f, -2f), "chest" to v(11f, 0f, 2f), "pelvis" to v(-10f, 0f, 3f), "neck" to v(4f, 0f, 2f), "head" to v(-2f, 10f, 4f), "hip_L" to v(-80f, 0f, 6f), "knee_L" to v(86f, 0f, 0f), "hip_R" to v(-98f, -6f, -24f), "knee_R" to v(70f, 0f, 0f), "ankle_R" to v(26f, 0f, 0f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, 0f, -8f), "clavicle_R" to v(0f, 5f, 11f), "elbow_L" to v(-10f, -18f, 0f), "elbow_R" to v(-30f, 18f, 0f), "shoulder_L" to v(-53f, -5f, 57f), "shoulder_R" to v(-48f, 10f, -65f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    HUG_KNEES("무릎 안고 앉기", hands() + mapOf(
        "spine" to v(34f, 0f, 0f), "chest" to v(26f, 0f, 0f), "pelvis" to v(-14f, 0f, 0f), "neck" to v(14f, 0f, 0f), "head" to v(6f, 14f, 6f), "hip_L" to v(-120f, 0f, 2f), "hip_R" to v(-120f, 0f, -2f), "knee_L" to v(124f, 0f, 0f), "knee_R" to v(124f, 0f, 0f), "ankle_L" to v(18f, 0f, 0f), "ankle_R" to v(18f, 0f, 0f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, 8f, -25f), "clavicle_R" to v(0f, -8f, 30f), "elbow_L" to v(-3f, -18f, 0f), "elbow_R" to v(-29f, 18f, 0f), "shoulder_L" to v(-75f, 4f, 28f), "shoulder_R" to v(-66f, -8f, -36f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    KNEEL("한쪽 무릎 꿇기", hands() + mapOf(
        "spine" to v(27f, -2f, -9f), "chest" to v(13f, -4f, -8f), "head" to v(-6f, 0f, 0f), "hip_L" to v(4f, 0f, 0f), "knee_L" to v(92f, 0f, 0f), "ankle_L" to v(50f, 0f, 0f), "hip_R" to v(-88f, 0f, 4f), "knee_R" to v(90f, 0f, 0f), "ankle_R" to v(0f, 0f, 0f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_R" to v(0f, 1f, 5f), "elbow_L" to v(-20f, -18f, 0f), "elbow_R" to v(-9f, 18f, 0f), "shoulder_L" to v(6f, -14f, -8f), "shoulder_R" to v(-54f, 9f, -23f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    WAVE("손 흔들기", hands() + HandPose.OPEN.rotations("R") + mapOf(
        "spine" to v(-2f, 0f, -6f), "chest" to v(0f, 0f, -5f), "pelvis" to v(0f, 0f, 5f), "head" to v(-2f, 0f, 9f), "hip_R" to v(-2f, 6f, -3f), "hip_L" to v(-12f, -10f, -10f), "knee_L" to v(18f, 0f, 0f), "ankle_L" to v(-6f, -8f, 3f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_R" to v(0f, -25f, 26f), "elbow_L" to v(-14f, -18f, 0f), "elbow_R" to v(-113f, 0f, 0f), "shoulder_L" to v(4f, -14f, -4f), "shoulder_R" to v(-30f, 79f, 4f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 0f, -8f),
    )),
    THINK("생각하기", hands() + HandPose.GRIP.rotations("R") + mapOf(
        "spine" to v(4f, 0f, 0f), "chest" to v(4f, 0f, 0f), "neck" to v(10f, 0f, 0f), "head" to v(10f, -6f, 6f), "hip_L" to v(-3f, -6f, 2f), "hip_R" to v(-10f, 10f, 8f), "knee_R" to v(14f, 0f, 0f), "ankle_R" to v(-4f, 8f, -3f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, -3f, -22f), "clavicle_R" to v(0f, 10f, 10f), "elbow_L" to v(-86f, -18f, 0f), "elbow_R" to v(-144f, 18f, 0f), "shoulder_L" to v(-88f, 82f, -64f), "shoulder_R" to v(-80f, -63f, 58f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    ARMS_CROSSED("팔짱 끼기", hands(HandPose.GRIP) + mapOf(
        "spine" to v(-8f, 0f, -3f), "chest" to v(1f, 1f, 0f), "pelvis" to v(0f, 0f, 3f), "head" to v(4f, 0f, 0f), "hip_L" to v(-2f, -8f, -5f), "hip_R" to v(-2f, 8f, 5f), "ankle_L" to v(0f, -6f, 4f), "ankle_R" to v(0f, 6f, -4f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, 1f, -10f), "clavicle_R" to v(0f, 1f, 10f), "elbow_L" to v(-92f, -18f, 0f), "elbow_R" to v(-100f, 18f, 0f), "shoulder_L" to v(-8f, 90f, 7f), "shoulder_R" to v(1f, -90f, -5f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    POINT("앞을 가리키기", arms(l = Arm(6f, -14f, -8f, -24f), r = Arm(-88f, 0f, 6f, -6f)) + hands() + HandPose.POINT.rotations("R") + mapOf(
        "pelvis" to v(0f, -14f, 0f), "spine" to v(0f, -8f, 0f), "chest" to v(0f, -8f, 0f), "head" to v(0f, 22f, 0f),
        "hip_L" to v(6f, -10f, -6f), "hip_R" to v(-14f, 4f, 5f), "knee_R" to v(12f, 0f, 0f), "ankle_R" to v(2f, 0f, 0f), "ankle_L" to v(-6f, -8f, 4f),
    )),
    LOOK_BACK("뒤돌아보기", arms(l = Arm(10f, -14f, -8f, -18f), r = Arm(-6f, 14f, 6f, -26f)) + hands() + mapOf(
        "pelvis" to v(0f, 0f, -5f), "spine" to v(-4f, 24f, 5f), "chest" to v(-3f, 22f, 4f), "neck" to v(0f, 34f, 0f), "head" to v(-2f, 24f, -4f),
        "hip_L" to v(-2f, -4f, 3f), "hip_R" to v(-10f, 6f, 9f), "knee_R" to v(16f, 0f, 0f), "ankle_R" to v(-6f, 6f, -4f),
    )),
    FIGHT("격투 자세", hands(HandPose.FIST) + mapOf(
        "spine" to v(10f, -6f, 0f), "chest" to v(8f, -8f, 0f), "pelvis" to v(4f, 30f, 0f), "neck" to v(4f, -10f, 0f), "head" to v(4f, -8f, 0f), "hip_L" to v(-38f, -10f, -14f), "knee_L" to v(44f, 0f, 0f), "ankle_L" to v(-10f, 0f, 8f), "hip_R" to v(-6f, 24f, 20f), "knee_R" to v(40f, 0f, 0f), "ankle_R" to v(-20f, 14f, -8f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, -25f, -25f), "clavicle_R" to v(0f, 25f, 30f), "elbow_L" to v(-90f, -18f, 0f), "elbow_R" to v(-123f, 18f, 0f), "shoulder_L" to v(-68f, 45f, 14f), "shoulder_R" to v(-59f, -60f, 2f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    SWORD("검 치켜들기", hands(HandPose.GRIP) + mapOf(
        "spine" to v(-8f, 8f, 0f), "chest" to v(-10f, 8f, 0f), "pelvis" to v(0f, 14f, 0f), "neck" to v(8f, -12f, 0f), "head" to v(6f, -10f, 0f), "hip_L" to v(-44f, -8f, -12f), "knee_L" to v(48f, 0f, 0f), "ankle_L" to v(-6f, 0f, 6f), "hip_R" to v(22f, 20f, 14f), "knee_R" to v(16f, 0f, 0f), "ankle_R" to v(-34f, 10f, -6f),
        // Hands placed by dragging them (IK), then fixed.
        "clavicle_L" to v(0f, -5f, 4f), "clavicle_R" to v(0f, 2f, -2f), "elbow_L" to v(-53f, -18f, 0f), "elbow_R" to v(-3f, 18f, 0f), "shoulder_L" to v(-152f, 31f, -31f), "shoulder_R" to v(-167f, -30f, 19f),
        "wrist_L" to v(0f, -20f, 0f), "wrist_R" to v(0f, 20f, 0f),
    )),
    LIE_BACK("뒤로 기대앉기", arms(l = Arm(48f, -20f, -14f, -6f), r = Arm(48f, 20f, 14f, -6f)) + hands(HandPose.OPEN) + mapOf(
        "wrist_L" to v(60f, 0f, 0f), "wrist_R" to v(60f, 0f, 0f), "pelvis" to v(-32f, 0f, 0f), "spine" to v(4f, 0f, 0f), "chest" to v(4f, 0f, 0f), "neck" to v(14f, 0f, 0f), "head" to v(8f, 14f, 0f),
        "hip_L" to v(-58f, 0f, 0f), "knee_L" to v(6f, 0f, 0f), "ankle_L" to v(24f, 0f, 0f), "hip_R" to v(-100f, 0f, 4f), "knee_R" to v(96f, 0f, 0f), "ankle_R" to v(26f, 0f, 0f),
    )),
}

private fun v(x: Float, y: Float, z: Float) = Vec3(x, y, z)

/** Shoulder rotation and how far the elbow is bent. */
private class Arm(val x: Float, val y: Float, val z: Float, val elbow: Float)

private fun arms(l: Arm, r: Arm) = mapOf(
    "shoulder_L" to v(l.x, l.y, l.z), "elbow_L" to v(l.elbow, -18f, 0f), "wrist_L" to v(0f, -40f, 0f),
    "shoulder_R" to v(r.x, r.y, r.z), "elbow_R" to v(r.elbow, 18f, 0f), "wrist_R" to v(0f, 40f, 0f),
)

private fun hands(pose: HandPose = HandPose.RELAXED) = pose.rotations("L") + pose.rotations("R")
