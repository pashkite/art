package com.pashkite.artium.core.content

/**
 * Optional level diagnosis (PRODUCT_SPEC §1 "진단").
 *
 * Ten tasks: straight lines ×3, circles/ellipses ×3, one perspective box, one value (shading)
 * study, one gesture sketch and one free task in the learner's field of interest. Geometry tasks
 * are scored by [ObjectiveEvaluator] from the learner's real strokes; tasks that cannot be judged
 * objectively are self-rated. Every task can be skipped, and a skipped or empty task is reported
 * as "미측정" — never filled with an assumed number. There is no single overall art score.
 */
enum class DiagnosisSkill(val labelKo: String) {
    LINE("직선"),
    CIRCLE("원·타원"),
    PERSPECTIVE("상자 투시"),
    VALUE("명암"),
    GESTURE("인체 동세"),
    FREE("관심 분야 자유 과제"),
}

enum class DiagnosisMode { OBJECTIVE, SELF_RATED }

data class DiagnosisTask(
    val id: String,
    val skill: DiagnosisSkill,
    val mode: DiagnosisMode,
    val instructionKo: String,
    /** Guide spec in the 1080 x 1080 exercise space; empty object for self-rated tasks. */
    val guideSpecJson: String,
    /** For self-rated tasks: what the learner checks before rating. */
    val selfCheckKo: List<String> = emptyList(),
)

/** Self rating for tasks that cannot be scored objectively. */
enum class SelfRating(val labelKo: String) {
    CONFIDENT("기준을 대부분 지켰다"),
    PARTLY("일부만 지켰다"),
    STRUGGLED("어려웠다"),
}

/** What the learner actually did on one task. Exactly one of the result fields is set, or none if skipped. */
data class DiagnosisTaskResult(
    val taskId: String,
    val objectiveScore: Int? = null,
    val selfRating: SelfRating? = null,
)

enum class FindingStatus { MEASURED, SELF_RATED, UNMEASURED }

data class SkillFinding(
    val skill: DiagnosisSkill,
    val status: FindingStatus,
    /** Mean objective score of the measured tasks for this skill; null unless [status] is MEASURED. */
    val meanScore: Int?,
    val selfRating: SelfRating?,
    val measuredTasks: Int,
    val totalTasks: Int,
    val evidenceKo: String,
)

data class DiagnosisReport(
    val findings: List<SkillFinding>,
    val recommendedTrackIds: List<String>,
    val rationaleKo: List<String>,
)

object DiagnosisTasks {
    val ALL: List<DiagnosisTask> = listOf(
        DiagnosisTask(
            "DX-LINE-1", DiagnosisSkill.LINE, DiagnosisMode.OBJECTIVE,
            "두 점을 한 획의 수평선으로 이으세요.",
            """{"targetType":"LINE_SEGMENTS","segments":[{"x1":200,"y1":320,"x2":880,"y2":320}],"tolerancePx":26.0}""",
        ),
        DiagnosisTask(
            "DX-LINE-2", DiagnosisSkill.LINE, DiagnosisMode.OBJECTIVE,
            "두 점을 한 획의 사선으로 이으세요.",
            """{"targetType":"LINE_SEGMENTS","segments":[{"x1":220,"y1":840,"x2":860,"y2":360}],"tolerancePx":26.0}""",
        ),
        DiagnosisTask(
            "DX-LINE-3", DiagnosisSkill.LINE, DiagnosisMode.OBJECTIVE,
            "위에서 아래로 긴 수직선을 한 획으로 그으세요.",
            """{"targetType":"LINE_SEGMENTS","segments":[{"x1":540,"y1":160,"x2":540,"y2":920}],"tolerancePx":26.0}""",
        ),
        DiagnosisTask(
            "DX-CIRCLE-1", DiagnosisSkill.CIRCLE, DiagnosisMode.OBJECTIVE,
            "표시된 중심과 네 점을 지나는 큰 원을 한 번에 그리세요.",
            """{"targetType":"CIRCLE","cx":540,"cy":540,"rx":250,"ry":250,"tolerancePx":28.0}""",
        ),
        DiagnosisTask(
            "DX-CIRCLE-2", DiagnosisSkill.CIRCLE, DiagnosisMode.OBJECTIVE,
            "왼쪽 위에 작은 원을 그리세요.",
            """{"targetType":"CIRCLE","cx":360,"cy":380,"rx":140,"ry":140,"tolerancePx":28.0}""",
        ),
        DiagnosisTask(
            "DX-CIRCLE-3", DiagnosisSkill.CIRCLE, DiagnosisMode.OBJECTIVE,
            "표시된 네 점을 지나는 기울어진 타원을 그리세요.",
            """{"targetType":"ELLIPSE","cx":540,"cy":560,"rx":320,"ry":150,"rotationDeg":-20,"tolerancePx":30.0}""",
        ),
        DiagnosisTask(
            "DX-BOX-1", DiagnosisSkill.PERSPECTIVE, DiagnosisMode.OBJECTIVE,
            "수평선 위의 소실점을 향해 안쪽 모서리가 모이는 상자를 하나 그리세요(정면 사각형 + 소실점으로 향하는 모서리).",
            """{"targetType":"VANISHING_POINT","horizonY":300,"vanishingPoints":[{"x":540,"y":300}],"toleranceDeg":8.0}""",
        ),
        DiagnosisTask(
            "DX-VALUE-1", DiagnosisSkill.VALUE, DiagnosisMode.SELF_RATED,
            "왼쪽 위에서 빛이 오는 공(구)을 그리고 명암을 넣으세요.",
            "{}",
            listOf("밝은 면·중간 면·어두운 면이 구분되는가", "그림자가 빛의 반대쪽(오른쪽 아래)에 있는가", "공이 바닥에 닿는 곳이 가장 어두운가"),
        ),
        DiagnosisTask(
            "DX-GESTURE-1", DiagnosisSkill.GESTURE, DiagnosisMode.SELF_RATED,
            "한쪽 다리에 체중을 싣고 서 있는 사람을 60초 안에 동세선과 덩어리로만 그리세요.",
            "{}",
            listOf("머리에서 발까지 한 줄의 동세선이 보이는가", "어깨선과 골반선이 서로 반대로 기울었는가", "체중을 실은 발이 머리 아래쪽에 있는가"),
        ),
        DiagnosisTask(
            "DX-FREE-1", DiagnosisSkill.FREE, DiagnosisMode.SELF_RATED,
            "관심 있는 분야(캐릭터, 웹툰 한 컷, 풍경 등)를 자유롭게 5분 동안 그리세요.",
            "{}",
            listOf("그리고 싶은 것의 큰 형태를 먼저 잡았는가", "끝까지 완성했는가", "다음에 더 배우고 싶은 점이 분명해졌는가"),
        ),
    )
}

object LevelDiagnosisEngine {
    /** Objective threshold for "stable" basics, the same bar the mastery rules use (PRODUCT_SPEC §1). */
    const val STABLE_SCORE = 80

    fun report(
        results: List<DiagnosisTaskResult>,
        confidenceSelfCheck: Int,
        preferredGoalTrack: String,
        tasks: List<DiagnosisTask> = DiagnosisTasks.ALL,
    ): DiagnosisReport {
        val byId = results.associateBy { it.taskId }
        val findings = DiagnosisSkill.entries.mapNotNull { skill ->
            val skillTasks = tasks.filter { it.skill == skill }
            if (skillTasks.isEmpty()) return@mapNotNull null
            val scores = skillTasks.mapNotNull { byId[it.id]?.objectiveScore }
            val ratings = skillTasks.mapNotNull { byId[it.id]?.selfRating }
            when {
                scores.isNotEmpty() -> {
                    val mean = scores.average().toInt()
                    SkillFinding(
                        skill, FindingStatus.MEASURED, mean, null, scores.size, skillTasks.size,
                        "${skill.labelKo}: 측정 ${scores.size}/${skillTasks.size}회, 과제별 ${scores.joinToString("·")}점 (평균 ${mean}점)" +
                            if (scores.size < skillTasks.size) " — 일부 미측정" else "",
                    )
                }
                ratings.isNotEmpty() -> {
                    val worst = ratings.maxBy { it.ordinal }
                    SkillFinding(
                        skill, FindingStatus.SELF_RATED, null, worst, 0, skillTasks.size,
                        "${skill.labelKo}: 자가 점검 '${worst.labelKo}' (객관 점수 없음)",
                    )
                }
                else -> SkillFinding(
                    skill, FindingStatus.UNMEASURED, null, null, 0, skillTasks.size,
                    "${skill.labelKo}: 미측정 (건너뛰었거나 그리지 않음)",
                )
            }
        }
        val f = findings.associateBy { it.skill }
        val recs = linkedSetOf<String>()
        val why = mutableListOf<String>()

        fun weak(skill: DiagnosisSkill) = f[skill]?.let {
            (it.status == FindingStatus.MEASURED && (it.meanScore ?: 0) < STABLE_SCORE) ||
                (it.status == FindingStatus.SELF_RATED && it.selfRating != SelfRating.CONFIDENT)
        } ?: false

        fun unmeasured(skill: DiagnosisSkill) = f[skill]?.status == FindingStatus.UNMEASURED

        when {
            weak(DiagnosisSkill.LINE) || weak(DiagnosisSkill.CIRCLE) -> {
                recs += "F01"; why += "직선 또는 원·타원 측정값이 ${STABLE_SCORE}점 미만이라 F01 선과 도형을 추천합니다."
            }
            unmeasured(DiagnosisSkill.LINE) && unmeasured(DiagnosisSkill.CIRCLE) -> {
                recs += "F01"; why += "선·원 과제를 측정하지 않아 기초인 F01 선과 도형부터 추천합니다(측정하면 추천이 바뀔 수 있습니다)."
            }
        }
        if (weak(DiagnosisSkill.PERSPECTIVE)) {
            recs += "F03"; recs += "F04"; why += "상자 투시 측정값이 ${STABLE_SCORE}점 미만이라 F03 입체와 공간, F04 원근법을 추천합니다."
        }
        if (weak(DiagnosisSkill.VALUE)) {
            recs += "F05"; why += "명암 자가 점검 결과에 따라 F05 빛과 명암을 추천합니다."
        }
        if (weak(DiagnosisSkill.GESTURE)) {
            recs += "H01"; why += "동세 자가 점검 결과에 따라 H01 인체 기초와 동세를 추천합니다."
        }
        if (confidenceSelfCheck <= 2) {
            recs += "F02"; why += "자신감 자가 응답이 낮아 관찰 연습(F02)을 함께 추천합니다."
        }
        if (preferredGoalTrack.isNotBlank()) {
            recs += preferredGoalTrack; why += "관심 분야로 고른 $preferredGoalTrack 트랙을 함께 추천합니다."
        }
        if (recs.isEmpty()) {
            recs += listOf("F02", "F05"); why += "측정한 기초가 안정적이라 관찰(F02)과 명암(F05)으로 넓혀 가기를 추천합니다."
        }
        findings.filter { it.status == FindingStatus.UNMEASURED }.takeIf { it.isNotEmpty() }?.let { u ->
            why += "미측정: ${u.joinToString(", ") { it.skill.labelKo }}. 이 항목은 추천 근거로 쓰지 않았습니다."
        }
        why += "총합 점수로 수준을 정하지 않으며, 20개 트랙은 잠금 없이 모두 열려 있습니다."
        return DiagnosisReport(findings, recs.toList(), why)
    }
}
